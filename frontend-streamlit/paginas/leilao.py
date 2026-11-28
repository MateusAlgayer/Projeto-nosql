"""Sala do leilão: estado (RD01), lance atômico (RD02) e ranking top N (RD03)."""
import pandas as pd
import streamlit as st

import api

st.title("⏱️ Sala do leilão")

if "id" in st.query_params:
    st.session_state["leilao_id"] = int(st.query_params["id"])
leilao_id = st.number_input("Leilão nº", min_value=1, step=1, value=st.session_state.get("leilao_id", 1))
st.session_state["leilao_id"] = int(leilao_id)
st.query_params["id"] = str(leilao_id)
usuario = int(st.session_state["usuario_id"])


@st.fragment(run_every="1s")
def estado_ao_vivo():
    try:
        l = api.get(f"/leiloes/{leilao_id}")
        ranking = api.get(f"/leiloes/{leilao_id}/ranking", n=10)
    except api.ErroApi as e:
        api.mostrar_erro(e)
        return
    st.session_state["lance_minimo"] = l.get("lance_minimo")
    st.session_state["status_leilao"] = l["status"]

    st.subheader(f"{l['carta_nome']}  ·  {l['condicao']} · {l['idioma']}")
    st.caption(f"Carta #{l['carta_id']} · vendedor {l['vendedor_id']} · incremento {api.brl(l['incremento'])}"
               f" · criado em {api.data_hora(l['criado_em'])}")

    c1, c2, c3, c4 = st.columns(4)
    c1.metric("Maior lance", api.brl(l.get("maior_lance")) if l["qtd_lances"] else "sem lances")
    lider = l.get("lider_id")
    c2.metric("Líder", ("👑 você" if lider == usuario else f"usuário {lider}") if lider else "—")
    c3.metric("Lances", l["qtd_lances"])
    if l["status"] == "ATIVO":
        c4.metric("⏱️ Encerra em", api.cronometro(l["restante_ms"]))
        st.progress(min(1.0, l["restante_ms"] / 60_000), text=f"Lance mínimo agora: **{api.brl(l['lance_minimo'])}**")
    else:
        c4.metric("Status", l["status"])
        if l["status"] == "VENDIDO":
            ganhou = " 🎉 Você venceu!" if lider == usuario else ""
            st.success(f"Vendido por **{api.brl(l['maior_lance'])}** para o usuário {lider} em "
                       f"{api.data_hora(l.get('encerrado_em'))}.{ganhou}")
        else:
            st.info("Leilão encerrado sem lances.")

    st.markdown("##### 🏆 Top 10 lances")
    if ranking:
        st.dataframe(pd.DataFrame([{
            "#": r["posicao"], "Lance": r["lance_id"], "Usuário": ("👑 " if r["posicao"] == 1 else "") + str(r["usuario_id"]),
            "Valor": api.brl(r["valor"]), "Quando": api.data_hora(r["data_hora"]),
        } for r in ranking]), hide_index=True, width="stretch")
    else:
        st.caption("Ainda sem lances.")


estado_ao_vivo()

st.divider()
st.markdown(f"##### Dar lance como usuário **{usuario}**")


def enviar(valor):
    try:
        r = api.post(f"/leiloes/{leilao_id}/lances", {"usuario_id": usuario, "valor": round(float(valor), 2)})
        st.toast(f"Lance {r['lance_id']} de {api.brl(r['valor'])} aceito! Cronômetro +2 s", icon="✅")
        if not r.get("persistido_no_historico", True):
            st.toast("Histórico indisponível: lance guardado no outbox para reprocesso.", icon="⏳")
    except api.ErroApi as e:
        api.mostrar_erro(e)


minimo = st.session_state.get("lance_minimo")
if st.session_state.get("status_leilao") == "ATIVO" and minimo is not None:
    c1, c2 = st.columns([1, 2])
    if c1.button(f"⚡ Lance mínimo ({api.brl(minimo)})", type="primary", width="stretch"):
        enviar(minimo)
    with c2.form("lance", clear_on_submit=False, border=False):
        f1, f2 = st.columns([2, 1])
        valor = f1.number_input("Valor do lance (R$)", min_value=0.01, value=float(minimo), step=1.0, format="%.2f",
                                label_visibility="collapsed")
        if f2.form_submit_button("Dar lance", width="stretch"):
            enviar(valor)
else:
    st.caption("Este leilão não está aceitando lances.")

st.page_link("paginas/historico.py", label="Ver histórico completo de lances (Cassandra)", icon="📜")
