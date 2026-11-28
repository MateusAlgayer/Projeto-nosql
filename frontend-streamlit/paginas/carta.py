"""Detalhe da carta: documento (RD06), histórico de preços (RD05) e recomendações em grafo (RD07)."""
import json

import altair as alt
import pandas as pd
import streamlit as st

import api

st.title("🔎 Detalhe da carta")

if "id" in st.query_params:
    st.session_state["carta_id"] = int(st.query_params["id"])
carta_id = int(st.number_input("Carta nº", min_value=1, step=1, value=st.session_state.get("carta_id", 1)))
st.session_state["carta_id"] = carta_id
st.query_params["id"] = str(carta_id)

try:
    carta = api.get(f"/cartas/{carta_id}")
    modelos = api.get("/cartas/modelos")
except api.ErroApi as e:
    api.mostrar_erro(e)
    st.stop()

comuns = modelos["campos_comuns"]
st.subheader(f"{api.ICONE_TCG.get(carta['modelo_carta'], '')} {carta['nome_carta']}")
c1, c2, c3, c4 = st.columns(4)
c1.metric("TCG", api.NOME_TCG.get(carta["modelo_carta"], carta["modelo_carta"]))
c2.metric("Condição", carta["estado_carta"])
c3.metric("Idioma", carta["idioma"])
c4.metric("ID", carta["id_carta"])

extras = {k: v for k, v in carta.items() if k not in comuns}
if extras:
    st.markdown("**Atributos específicos** (campos dinâmicos do documento)")
    st.dataframe(pd.DataFrame([{"Campo": k, "Valor": ", ".join(map(str, v)) if isinstance(v, list)
                                else json.dumps(v, ensure_ascii=False) if isinstance(v, dict) else str(v)}
                               for k, v in extras.items()]), hide_index=True, width="stretch")

if st.button("🔨 Leiloar esta carta"):
    st.session_state["carta_para_leiloar"] = carta_id
    st.switch_page("paginas/novo_leilao.py")

aba_precos, aba_rec, aba_rel, aba_editar = st.tabs(
    ["📈 Histórico de preços", "✨ Recomendações", "🔗 Relações do grafo", "✏️ Editar / excluir"])

# ---------------------------------------------------------------- RD05
with aba_precos:
    meses = st.select_slider("Período", options=[3, 6, 12, 24], value=12, format_func=lambda m: f"{m} meses")
    try:
        h = api.get(f"/historico/cartas/{carta_id}/precos", meses=meses)
    except api.ErroApi as e:
        api.mostrar_erro(e)
        h = None
    if h and h["vendas"]:
        r = h["resumo"]
        m1, m2, m3, m4, m5 = st.columns(5)
        m1.metric("Vendas", r["vendas"])
        m2.metric("Mediana", api.brl(r["mediana"]))
        m3.metric("Média", api.brl(r["media"]))
        m4.metric("Mín – Máx", f"{api.brl(r['minimo'])} – {api.brl(r['maximo'])}")
        m5.metric("Última venda", api.brl(r["ultimo"]))

        df = pd.DataFrame(h["vendas"])
        df["data_venda"] = pd.to_datetime(df["data_venda"], format="ISO8601", utc=True).dt.tz_convert("America/Sao_Paulo")
        df["valor_final"] = df["valor_final"].astype(float)
        pontos = alt.Chart(df).mark_circle(size=60).encode(
            x=alt.X("data_venda:T", title="Data da venda"),
            y=alt.Y("valor_final:Q", title="Valor final (R$)", scale=alt.Scale(zero=False)),
            tooltip=[alt.Tooltip("data_venda:T", title="Data", format="%d/%m/%Y %H:%M"),
                     alt.Tooltip("valor_final:Q", title="Valor", format=",.2f"),
                     alt.Tooltip("leilao_id:Q", title="Leilão")])
        tendencia = alt.Chart(df).transform_loess("data_venda", "valor_final", bandwidth=0.5).mark_line(strokeWidth=2)\
            .encode(x="data_venda:T", y="valor_final:Q")
        mediana = alt.Chart(pd.DataFrame({"m": [float(r["mediana"])]})).mark_rule(strokeDash=[4, 4], color="gray")\
            .encode(y="m:Q")
        st.altair_chart(pontos + tendencia + mediana, width="stretch")

        st.markdown("**Este preço é justo?**")
        oferta = st.number_input("Valor que você está vendo (R$)", min_value=0.0, value=float(r["mediana"]), step=1.0)
        desvio = (oferta - float(r["mediana"])) / float(r["mediana"]) * 100
        if oferta < float(r["minimo"]):
            st.success(f"Abaixo de todas as vendas do período ({desvio:+.0f}% vs. mediana). Ótimo negócio!")
        elif oferta > float(r["maximo"]):
            st.error(f"Acima de todas as vendas do período ({desvio:+.0f}% vs. mediana).")
        elif abs(desvio) <= 10:
            st.info(f"Preço justo: {desvio:+.0f}% em relação à mediana.")
        else:
            st.warning(f"{desvio:+.0f}% em relação à mediana; dentro da faixa histórica.")
        with st.expander("Vendas (partições carta_id + ano_mes no Cassandra)"):
            st.dataframe(df.sort_values("data_venda", ascending=False)
                         .assign(data_venda=lambda d: d["data_venda"].dt.strftime("%d/%m/%Y %H:%M"),
                                 valor_final=lambda d: d["valor_final"].map(api.brl)),
                         hide_index=True, width="stretch")
    elif h:
        st.info("Esta carta ainda não foi vendida no período.")

# ---------------------------------------------------------------- RD07
with aba_rec:
    c1, c2, c3 = st.columns(3)
    tipo = c1.selectbox("Tipo de relação", ["TODOS", "SIMILAR", "SINERGIA"])
    prof = c2.slider("Graus de distância", 1, 4, 2)
    limite = c3.slider("Quantidade", 3, 30, 10)
    try:
        recs = api.get(f"/cartas/{carta_id}/recomendacoes", tipo=tipo, profundidade=prof, limite=limite)
    except api.ErroApi as e:
        api.mostrar_erro(e)
        recs = []
    if recs:
        st.dataframe(pd.DataFrame([{
            "ID": x["carta_id"], "Carta": f"{api.ICONE_TCG.get(x['modelo'], '')} {x['nome']}",
            "Score": x["score"], "Graus": x["grau"], "Caminho": " → ".join(x["caminho"]),
        } for x in recs]), hide_index=True, width="stretch",
            column_config={"Score": st.column_config.ProgressColumn("Score", min_value=0, max_value=1, format="%.3f")})
        st.caption("Score = produto dos pesos das arestas do melhor caminho. Relações indiretas valem menos.")
    else:
        st.info("Nenhuma recomendação. Cadastre relações na aba ao lado.")

    g = api.get(f"/cartas/{carta_id}/grafo", profundidade=min(prof, 2))
    if g["arestas"]:
        cores = {"SIMILAR": "#2563eb", "SINERGIA": "#c2410c"}
        linhas = ['graph G {', 'layout=neato; overlap=false; splines=true; node [shape=box, style="rounded,filled", '
                  'fillcolor="#f8fafc", fontname="Helvetica", fontsize=10]; edge [fontsize=9, fontname="Helvetica"];']
        for n in g["nos"]:
            destaque = ', fillcolor="#fde68a", penwidth=2' if n["id"] == carta_id else ""
            rotulo = (n["nome"] or str(n["id"])).replace('"', "'")
            linhas.append(f'n{n["id"]} [label="{rotulo}\\n#{n["id"]}"{destaque}];')
        for a in g["arestas"]:
            linhas.append(f'n{a["origem"]} -- n{a["destino"]} [label="{a["peso"]:.2f}", color="{cores[a["tipo"]]}", '
                          f'penwidth={1 + 3 * a["peso"]:.1f}, fontcolor="{cores[a["tipo"]]}"];')
        linhas.append("}")
        st.markdown("**Vizinhança no grafo** — <span style='color:#2563eb'>SIMILAR</span> · "
                    "<span style='color:#c2410c'>SINERGIA</span>", unsafe_allow_html=True)
        st.graphviz_chart("\n".join(linhas), width="stretch")

# ---------------------------------------------------------------- relações manuais
with aba_rel:
    try:
        rels = api.get(f"/cartas/{carta_id}/relacoes")
    except api.ErroApi as e:
        api.mostrar_erro(e)
        rels = []
    if rels:
        st.dataframe(pd.DataFrame([{"ID": r["carta_id"], "Carta": r["nome"], "Tipo": r["tipo"], "Peso": r["peso"],
                                    "Origem": "automática" if r["origem"] == "auto" else "manual"} for r in rels]),
                     hide_index=True, width="stretch")
    st.markdown("**Nova relação (ou atualizar peso)**")
    try:
        todas = [c for c in api.get("/cartas", limite=500) if c["id_carta"] != carta_id]
    except api.ErroApi:
        todas = []
    with st.form("relacao"):
        c1, c2, c3 = st.columns([3, 1, 1])
        destino = c1.selectbox("Carta destino", [c["id_carta"] for c in todas],
                               format_func=lambda i: next(f"#{c['id_carta']} {c['nome_carta']} ({c['idioma']})"
                                                          for c in todas if c["id_carta"] == i))
        tipo_rel = c2.selectbox("Tipo", ["SINERGIA", "SIMILAR"])
        peso = c3.number_input("Peso", min_value=0.01, max_value=1.0, value=0.8, step=0.05)
        b1, b2 = st.columns(2)
        criar = b1.form_submit_button("Salvar relação", type="primary")
        remover = b2.form_submit_button("Remover relação")
    if criar or remover:
        try:
            if criar:
                api.post(f"/cartas/{carta_id}/relacoes", {"destino_id": destino, "tipo": tipo_rel, "peso": peso})
            else:
                api.delete(f"/cartas/{carta_id}/relacoes/{destino}", tipo=tipo_rel)
            st.rerun()
        except api.ErroApi as e:
            api.mostrar_erro(e)

# ---------------------------------------------------------------- edição do documento
with aba_editar:
    st.caption("O documento é livre: adicione, altere ou remova qualquer campo além dos comuns.")
    corpo = {k: v for k, v in carta.items() if k != "id_carta"}
    texto = st.text_area("Documento (JSON)", json.dumps(corpo, ensure_ascii=False, indent=2), height=320)
    c1, c2 = st.columns(2)
    if c1.button("Salvar alterações", type="primary"):
        try:
            api.put(f"/cartas/{carta_id}", json.loads(texto))
            st.success("Carta atualizada (e similaridades recalculadas no grafo).")
            st.rerun()
        except json.JSONDecodeError as e:
            st.error(f"JSON inválido: {e}")
        except api.ErroApi as e:
            api.mostrar_erro(e)
    if c2.toggle("Quero excluir esta carta") and c2.button("Excluir definitivamente"):
        try:
            api.delete(f"/cartas/{carta_id}")
            st.session_state.pop("carta_id", None)
            st.switch_page("paginas/cartas.py")
        except api.ErroApi as e:
            api.mostrar_erro(e)
