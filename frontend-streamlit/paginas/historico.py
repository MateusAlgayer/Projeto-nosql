"""Histórico no Cassandra: lances por leilão (RD04) e vendas por vendedor."""
import altair as alt
import pandas as pd
import streamlit as st

import api

st.title("📈 Histórico")

aba_lances, aba_vendedor = st.tabs(["📜 Lances de um leilão", "🧾 Vendas por vendedor"])

with aba_lances:
    st.caption("Tabela lances_por_leilao: partição = leilao_id, ordenada por data_hora. Append-only, retenção de 5 anos.")
    leilao_id = int(st.number_input("Leilão nº", min_value=1, step=1, value=st.session_state.get("leilao_id", 1)))
    try:
        lances = api.get(f"/historico/leiloes/{leilao_id}/lances", limite=5000)
    except api.ErroApi as e:
        api.mostrar_erro(e)
        lances = []
    if lances:
        df = pd.DataFrame(lances)
        df["data_hora"] = pd.to_datetime(df["data_hora"], format="ISO8601", utc=True).dt.tz_convert("America/Sao_Paulo")
        df["valor"] = df["valor"].astype(float)
        st.metric("Lances registrados", len(df))
        st.altair_chart(alt.Chart(df).mark_line(point=True, interpolate="step-after").encode(
            x=alt.X("data_hora:T", title="Horário"), y=alt.Y("valor:Q", title="Valor (R$)", scale=alt.Scale(zero=False)),
            tooltip=["lance_id", "usuario_id", alt.Tooltip("valor:Q", format=",.2f"),
                     alt.Tooltip("data_hora:T", format="%d/%m %H:%M:%S")]), width="stretch")
        st.dataframe(df.assign(data_hora=df["data_hora"].dt.strftime("%d/%m/%Y %H:%M:%S.%f").str[:-3],
                               valor=df["valor"].map(api.brl)),
                     hide_index=True, width="stretch")
    else:
        st.info("Nenhum lance registrado para este leilão.")

with aba_vendedor:
    st.caption("Tabela vendas_por_vendedor: partição = (vendedor_id, ano_mes), ordenada por data_venda.")
    c1, c2 = st.columns(2)
    vendedor = int(c1.number_input("Vendedor (ID)", min_value=1, step=1, value=1001))
    meses = c2.select_slider("Período", options=[1, 3, 6, 12], value=12, format_func=lambda m: f"{m} meses")
    try:
        r = api.get(f"/historico/vendedores/{vendedor}/vendas", meses=meses)
    except api.ErroApi as e:
        api.mostrar_erro(e)
        r = None
    if r and r["itens"]:
        m1, m2 = st.columns(2)
        m1.metric("Vendas", r["vendas"])
        m2.metric("Total vendido", api.brl(r["total"]))
        df = pd.DataFrame(r["itens"])
        df["valor_final"] = df["valor_final"].astype(float)
        mensal = df.groupby("ano_mes", as_index=False)["valor_final"].sum()
        st.altair_chart(alt.Chart(mensal).mark_bar().encode(
            x=alt.X("ano_mes:O", title="Mês"), y=alt.Y("valor_final:Q", title="Total (R$)"),
            tooltip=["ano_mes", alt.Tooltip("valor_final:Q", format=",.2f")]), width="stretch")
        st.dataframe(df.assign(data_venda=df["data_venda"].map(api.data_hora), valor_final=df["valor_final"].map(api.brl)),
                     hide_index=True, width="stretch")
    elif r:
        st.info("Nenhuma venda deste vendedor no período.")
