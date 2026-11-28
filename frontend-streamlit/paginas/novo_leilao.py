"""Criação de leilão: a carta vem do catálogo (MongoDB), o estado vai para o Redis."""
import streamlit as st

import api

st.title("➕ Criar leilão")

try:
    cartas = api.get("/cartas", limite=500)
except api.ErroApi as e:
    api.mostrar_erro(e)
    st.stop()
if not cartas:
    st.info("Cadastre uma carta primeiro.")
    st.page_link("paginas/nova_carta.py", label="Cadastrar carta", icon="📝")
    st.stop()

opcoes = {c["id_carta"]: c for c in cartas}
pre = st.session_state.pop("carta_para_leiloar", None)
ids = list(opcoes)
carta_id = st.selectbox("Carta", ids, index=ids.index(pre) if pre in ids else 0,
                        format_func=lambda i: f"#{i} {api.ICONE_TCG.get(opcoes[i]['modelo_carta'], '')} "
                                              f"{opcoes[i]['nome_carta']} · {opcoes[i]['estado_carta']} · {opcoes[i]['idioma']}")

# Referência de preço justo vinda do histórico (Cassandra, RD05)
try:
    resumo = api.get(f"/historico/cartas/{carta_id}/precos", meses=12)["resumo"]
    if resumo["vendas"]:
        st.info(f"📈 Últimos 12 meses: {resumo['vendas']} vendas · mediana {api.brl(resumo['mediana'])} · "
                f"faixa {api.brl(resumo['minimo'])} – {api.brl(resumo['maximo'])}")
    else:
        st.caption("Sem vendas desta carta nos últimos 12 meses.")
except api.ErroApi:
    resumo = {"vendas": 0}

with st.form("novo"):
    c1, c2 = st.columns(2)
    sugestao = float(round(resumo["mediana"] * 0.6)) if resumo.get("mediana") else 10.0
    lance_inicial = c1.number_input("Lance inicial (R$)", min_value=0.01, value=sugestao, step=1.0, format="%.2f")
    incremento = c2.number_input("Incremento mínimo (R$)", min_value=0.01,
                                 value=max(1.0, float(round(sugestao * 0.03))), step=1.0, format="%.2f")
    c3, c4 = st.columns(2)
    minutos = c3.number_input("Duração (minutos)", min_value=0.25, max_value=7 * 24 * 60.0, value=5.0, step=1.0)
    vendedor = c4.number_input("Vendedor (ID)", min_value=1, step=1, value=int(st.session_state["usuario_id"]))
    if st.form_submit_button("Criar leilão", type="primary"):
        try:
            l = api.post("/leiloes", {"carta_id": carta_id, "vendedor_id": int(vendedor),
                                      "lance_inicial": round(lance_inicial, 2), "incremento": round(incremento, 2),
                                      "duracao_segundos": int(minutos * 60)})
            st.session_state["leilao_id"] = l["leilao_id"]
            st.switch_page("paginas/leilao.py")
        except api.ErroApi as e:
            api.mostrar_erro(e)
