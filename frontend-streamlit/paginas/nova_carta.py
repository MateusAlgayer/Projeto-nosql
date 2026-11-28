"""Cadastro de carta: campos comuns + campos sugeridos pelo TCG + quaisquer campos extras."""
import json

import pandas as pd
import streamlit as st

import api

st.title("📝 Cadastrar carta")

try:
    modelos = api.get("/cartas/modelos")
except api.ErroApi as e:
    api.mostrar_erro(e)
    st.stop()

modelo = st.segmented_control("TCG", modelos["modelos"], default="magic",
                              format_func=lambda m: f"{api.ICONE_TCG[m]} {api.NOME_TCG[m]}") or "magic"
st.caption("O schema é interpretado na leitura: os campos sugeridos abaixo são opcionais e você pode "
           "adicionar outros livremente.")

with st.form("carta"):
    c1, c2, c3 = st.columns([3, 1, 1])
    nome = c1.text_input("Nome da carta *")
    estado = c2.selectbox("Condição *", modelos["estados"], index=1)
    idioma = c3.selectbox("Idioma *", modelos["idiomas"])

    st.markdown(f"**Campos sugeridos para {api.NOME_TCG[modelo]}**")
    valores = {}
    sugeridos = modelos["campos_sugeridos"][modelo]
    cols = st.columns(2)
    for i, campo in enumerate(sugeridos):
        rotulo = f"{campo['nome']} — {campo['descricao']}"
        alvo = cols[i % 2]
        if campo["tipo"] == "numero":
            valores[campo["nome"]] = alvo.number_input(rotulo, min_value=0, step=1, value=None)
        elif campo["tipo"] == "lista":
            bruto = alvo.text_input(rotulo + " (separe por vírgula)")
            valores[campo["nome"]] = [p.strip() for p in bruto.split(",") if p.strip()] or None
        else:
            valores[campo["nome"]] = alvo.text_input(rotulo) or None

    st.markdown("**Campos extras** (nome livre; valores numéricos, listas JSON e objetos JSON são reconhecidos)")
    extras = st.data_editor(pd.DataFrame({"campo": pd.Series(dtype=str), "valor": pd.Series(dtype=str)}),
                            num_rows="dynamic", width="stretch", hide_index=True)
    enviar = st.form_submit_button("Cadastrar", type="primary")

if enviar:
    doc = {"modelo_carta": modelo, "nome_carta": nome, "estado_carta": estado, "idioma": idioma}
    doc.update({k: v for k, v in valores.items() if v not in (None, "", [])})
    for _, linha in extras.dropna(subset=["campo"]).iterrows():
        campo, valor = str(linha["campo"]).strip(), linha["valor"]
        if not campo:
            continue
        try:
            doc[campo] = json.loads(valor)
        except (TypeError, json.JSONDecodeError):
            doc[campo] = valor
    try:
        c = api.post("/cartas", doc)
        st.success(f"Carta #{c['id_carta']} cadastrada! Similaridades calculadas automaticamente no grafo.")
        st.session_state["carta_id"] = c["id_carta"]
        st.page_link("paginas/carta.py", label="Abrir a carta", icon="🔎")
        st.json(c)
    except api.ErroApi as e:
        api.mostrar_erro(e)
