# Leilão TCG – Frontend (Streamlit)

Interface do leilão de cartas TCG. Consome a API do backend Quarkus (repo irmão `../projeto-final-nosql`).

## Como rodar

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/streamlit run app.py        # http://localhost:8502
```

O backend precisa estar rodando em `http://localhost:8080`. Para mudar o endereço, use a variável
`LEILAO_API_URL` ou o campo **Configurações** da barra lateral. Com o banco vazio, a barra lateral mostra
o botão **Popular dados de exemplo**.

Não há login nesta etapa: o **ID de usuário** da barra lateral define quem você está simulando. Para ver a
disputa, abra duas abas com IDs diferentes.

## Páginas

| Página | O que mostra | Banco / requisito |
|---|---|---|
| Leilões ativos | Cartões com cronômetro (atualiza a cada 2 s), cartas em alta, encerrados recentes | Redis: `leiloes:ativos`, `cartas:em_alta:*` |
| Sala do leilão | Estado ao vivo (1 s), top 10 lances, lance mínimo em um clique ou valor livre | Redis: RD01, RD02, RD03 |
| Criar leilão | Escolha da carta com sugestão de preço pela mediana dos últimos 12 meses | MongoDB + Cassandra (RD05) |
| Catálogo | Busca pelos campos comuns ou por **qualquer campo dinâmico** | MongoDB (RD06) |
| Detalhe da carta | Atributos dinâmicos, gráfico de preços + "este preço é justo?", recomendações por grau, visualização do grafo, relações manuais, edição do documento em JSON | MongoDB, Cassandra (RD05), Neo4j (RD07) |
| Cadastrar carta | Campos comuns + campos sugeridos pelo TCG + campos extras livres | MongoDB (schema-on-read) |
| Histórico e vendas | Todos os lances de um leilão em ordem cronológica; vendas por vendedor por mês | Cassandra (RD04) |

## Estrutura

```
app.py          navegação e barra lateral
api.py          cliente HTTP da API + formatação (R$, datas, cronômetro)
paginas/        uma página por arquivo
```
