"""Leilão TCG – interface Streamlit."""
import streamlit as st

import api

st.set_page_config(page_title="Leilão TCG", page_icon="🃏", layout="wide")

st.session_state.setdefault("usuario_id", 2001)
st.session_state.setdefault("api_url", api.base_url())

with st.sidebar:
    st.markdown("### 🃏 Leilão TCG")
    st.number_input("Seu ID de usuário", min_value=1, step=1, key="usuario_id",
                    help="Não há login nesta etapa: escolha qual usuário você está simulando.")
    with st.expander("Configurações"):
        st.text_input("URL da API", key="api_url")
        try:
            s = api.get("/admin/status")
            st.caption(f"✅ API online · {s['cartas']} cartas · {s['leiloes_ativos']} leilões ativos"
                       + (f" · ⏳ {s['pendencias_historico']} pendências" if s["pendencias_historico"] else ""))
            if s["cartas"] == 0 and st.button("Popular dados de exemplo", width="stretch"):
                with st.spinner("Populando Redis, Cassandra, MongoDB e Neo4j..."):
                    r = api.post("/admin/seed")
                st.success(f"{r['cartas']} cartas, {r['vendas_historicas']} vendas históricas, "
                           f"{r['leiloes_ativos']} leilões ativos")
                st.rerun()
        except api.ErroApi as e:
            st.caption(f"🔌 {e.mensagem}")

pg = st.navigation({
    "Leilões": [
        st.Page("paginas/leiloes.py", title="Leilões ativos", icon="🔨", default=True),
        st.Page("paginas/leilao.py", title="Sala do leilão", icon="⏱️", url_path="sala"),
        st.Page("paginas/novo_leilao.py", title="Criar leilão", icon="➕", url_path="novo-leilao"),
    ],
    "Cartas": [
        st.Page("paginas/cartas.py", title="Catálogo", icon="📚", url_path="catalogo"),
        st.Page("paginas/carta.py", title="Detalhe da carta", icon="🔎", url_path="carta"),
        st.Page("paginas/nova_carta.py", title="Cadastrar carta", icon="📝", url_path="nova-carta"),
    ],
    "Histórico": [
        st.Page("paginas/historico.py", title="Histórico e vendas", icon="📈", url_path="historico"),
    ],
})
pg.run()
