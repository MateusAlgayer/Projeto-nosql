"""Catálogo (MongoDB): filtros pelos campos comuns ou por qualquer campo dinâmico (schema-on-read)."""
import pandas as pd
import streamlit as st

import api

st.title("📚 Catálogo de cartas")

try:
    modelos = api.get("/cartas/modelos")
except api.ErroApi as e:
    api.mostrar_erro(e)
    st.stop()

c1, c2, c3, c4 = st.columns([2, 3, 1, 1])
modelo = c1.selectbox("TCG", [""] + modelos["modelos"], format_func=lambda m: api.NOME_TCG.get(m, "Todos"))
nome = c2.text_input("Nome contém")
idioma = c3.selectbox("Idioma", [""] + modelos["idiomas"], format_func=lambda x: x or "Todos")
estado = c4.selectbox("Condição", [""] + modelos["estados"], format_func=lambda x: x or "Todas")
with st.expander("Filtrar por um campo dinâmico"):
    d1, d2 = st.columns(2)
    campo = d1.text_input("Campo", placeholder="ex.: arquetipo, raridade, tipo_energia, palavras_chave")
    valor = d2.text_input("Valor", placeholder="ex.: Olhos Azuis")

try:
    cartas = api.get("/cartas", modelo=modelo, nome=nome, idioma=idioma, estado=estado,
                     campo=campo if campo and valor else None, valor=valor if campo and valor else None, limite=500)
except api.ErroApi as e:
    api.mostrar_erro(e)
    st.stop()

st.caption(f"{len(cartas)} cartas encontradas. Cada documento tem os campos comuns e os próprios atributos do TCG.")
if not cartas:
    st.stop()

comuns = set(modelos["campos_comuns"])
df = pd.DataFrame([{
    "ID": c["id_carta"], "TCG": f"{api.ICONE_TCG.get(c['modelo_carta'], '')} {api.NOME_TCG.get(c['modelo_carta'])}",
    "Nome": c["nome_carta"], "Condição": c["estado_carta"], "Idioma": c["idioma"],
    "Raridade": c.get("raridade", ""), "Edição": c.get("edicao", ""),
    "Atributos extras": len([k for k in c if k not in comuns]),
} for c in cartas])
sel = st.dataframe(df, hide_index=True, width="stretch", on_select="rerun", selection_mode="single-row")
linhas = sel.selection.rows
if linhas:
    escolhida = int(df.iloc[linhas[0]]["ID"])
    b1, b2 = st.columns(2)
    if b1.button(f"🔎 Abrir carta #{escolhida}", type="primary", width="stretch"):
        st.session_state["carta_id"] = escolhida
        st.switch_page("paginas/carta.py")
    if b2.button("🔨 Leiloar esta carta", width="stretch"):
        st.session_state["carta_para_leiloar"] = escolhida
        st.switch_page("paginas/novo_leilao.py")
else:
    st.caption("Selecione uma linha para abrir a carta.")
