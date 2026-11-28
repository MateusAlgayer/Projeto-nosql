"""Lista de leilões ativos (Redis: índice leiloes:ativos + HMGET do estado) e cartas em alta."""
import pandas as pd
import streamlit as st

import api

st.title("🔨 Leilões ativos")
st.caption("Cada lance soma 2 segundos ao cronômetro. Quando ele zera, a carta é vendida pelo último lance.")


def abrir_leilao(leilao_id: int):
    st.session_state["leilao_id"] = leilao_id
    st.switch_page("paginas/leilao.py")


@st.fragment(run_every="2s")
def painel():
    try:
        em_alta = api.get("/leiloes/em-alta", limite=5)
        ativos = api.get("/leiloes", status="ativos", limite=60)
    except api.ErroApi as e:
        api.mostrar_erro(e)
        return

    if em_alta:
        st.markdown("**🔥 Em alta hoje:** " + " · ".join(
            f"{api.ICONE_TCG.get(c.get('modelo_carta'), '')} {c.get('nome') or c['carta_id']} ({c['lances_hoje']} lances)"
            for c in em_alta))

    if not ativos:
        st.info("Nenhum leilão ativo no momento. Crie um em **Criar leilão**.")
        return

    colunas = st.columns(3)
    for i, l in enumerate(ativos):
        with colunas[i % 3].container(border=True):
            urgente = l["restante_ms"] < 30_000
            st.markdown(f"#### {l['carta_nome']}")
            st.caption(f"Leilão #{l['leilao_id']} · {l['condicao']} · {l['idioma']} · vendedor {l['vendedor_id']}")
            c1, c2 = st.columns(2)
            c1.metric("Maior lance" if l["qtd_lances"] else "Lance inicial",
                      api.brl(l.get("maior_lance") or l["lance_inicial"]),
                      f"{l['qtd_lances']} lances", delta_color="off")
            c2.metric("⏱️ Encerra em", api.cronometro(l["restante_ms"]),
                      "últimos segundos!" if urgente else None, delta_color="inverse" if urgente else "off")
            st.button("Entrar na sala", key=f"abrir-{l['leilao_id']}", width="stretch",
                      on_click=abrir_leilao, args=(l["leilao_id"],), type="primary" if urgente else "secondary")


painel()

st.divider()
st.subheader("Encerrados recentemente")
try:
    encerrados = api.get("/leiloes", status="encerrados", limite=20)
except api.ErroApi as e:
    api.mostrar_erro(e)
    encerrados = []
if encerrados:
    df = pd.DataFrame([{
        "Leilão": l["leilao_id"], "Carta": l["carta_nome"], "Status": l["status"],
        "Valor final": api.brl(l.get("maior_lance")), "Vencedor": l.get("lider_id"),
        "Lances": l["qtd_lances"], "Encerrado em": api.data_hora(l.get("encerrado_em")),
    } for l in encerrados])
    st.dataframe(df, hide_index=True, width="stretch")
else:
    st.caption("Nenhum leilão encerrado ainda.")
