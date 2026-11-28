# Leilão TCG – Backend (Quarkus)

API REST do e-commerce de leilão de cartas TCG. Usa as quatro famílias NoSQL, cada uma no
padrão de acesso em que funciona melhor:

| Família | Banco | O que guarda | Requisitos |
|---|---|---|---|
| Chave-Valor | **Redis** | Estado do leilão ativo, ranking de lances (Sorted Set), cartas em alta | RD01, RD02, RD03, RNF01, RNF02 |
| Wide-Column | **Cassandra** | Histórico de lances, preços por carta, vendas por vendedor | RD04, RD05, RNF03, RNF05, RNF06 |
| Documento | **MongoDB** | Catálogo de cartas com campos dinâmicos (schema-on-read) | RD06 |
| Grafo | **Neo4j** | Similaridade/sinergia ponderada entre cartas | RD07 |

O frontend (Streamlit) fica no repositório irmão `../frontend-streamlit`.

## Como rodar

Pré-requisitos: Java 25 e Docker.

```bash
docker compose up -d --wait          # Redis, Cassandra, MongoDB e Neo4j (o Cassandra leva ~1 min)
./mvnw quarkus:dev                   # API em http://localhost:8080
curl -X POST localhost:8080/admin/seed   # dados de exemplo nos 4 bancos
```

* Swagger UI: http://localhost:8080/q/swagger-ui
* Health (todos os bancos): http://localhost:8080/q/health
* Neo4j Browser: http://localhost:7474 (neo4j / leilaotcg123)
* Reset completo (somente em dev): `curl -X DELETE localhost:8080/admin/dados`

Testes unitários: `./mvnw test`.

## Contexto 1 – Leilão ativo (Redis)

Chaves (a hash tag `{id}` põe todas as chaves de um leilão no mesmo slot do Redis Cluster, ou seja,
no mesmo nó líder):

| Chave | Tipo | Conteúdo |
|---|---|---|
| `leilao:{id}:estado` | Hash | `maior_lance`, `lider_id`, `incremento`, `qtd_lances`, `encerra_em`, `status`, `carta_id`, `vendedor_id`... |
| `leilao:{id}:ranking` | Sorted Set | score = valor, membro = `lance:003` |
| `leilao:{id}:lances` | Hash | `lance:003` → `usuario|valor|epoch_ms` |
| `leiloes:ativos` | Sorted Set | score = `encerra_em`, índice para listagem e encerramento |
| `leiloes:encerrados` | Sorted Set | últimos 200 leilões encerrados |
| `cartas:em_alta:AAAA-MM-DD` | Sorted Set | lances por carta no dia (TTL 2 dias) |

* **RD01**: `GET /leiloes/{id}` faz um `HMGET` com só os campos necessários, numa operação O(1).
* **RD02**: `POST /leiloes/{id}/lances` executa o script Lua [`dar_lance.lua`](src/main/resources/lua/dar_lance.lua),
  que lê, valida e grava atomicamente, com ordem total por leilão. Valida se o leilão está ativo, se o
  lance é ≥ lance mínimo (`maior_lance + incremento`), se o lance não é do vendedor e se o usuário já
  não é o líder. Cada lance aceito soma **2 s** ao `encerra_em`. O relógio é o `TIME` do próprio Redis,
  a mesma fonte para todas as instâncias.
* **RD03**: `GET /leiloes/{id}/ranking?n=10` usa `ZRANGE ... REV`. A ordenação é mantida na escrita, em O(log N).
* **Encerramento**: um job a cada 500 ms busca em `leiloes:ativos` os leilões vencidos e roda
  [`encerrar_leilao.lua`](src/main/resources/lua/encerrar_leilao.lua). O script só encerra se o cronômetro
  real zerou, e só uma instância consegue encerrar. Ao vender, grava a venda no Cassandra.

Teste de carga local: 500 lances concorrentes (100 em paralelo) no mesmo leilão em ~0,7 s, sem erros.
Todos os lances aceitos aparecem no histórico, em ordem estritamente crescente.

## Contexto 2 – Histórico (Cassandra)

Keyspace `leilao_tcg` com `NetworkTopologyStrategy` (RF=1 em dev; `%prod` usa **RF=3**). Escrita em
**QUORUM** e TTL de **5 anos** em todas as tabelas. Modelagem query-first: uma tabela por consulta.

```sql
lances_por_leilao          PRIMARY KEY ((leilao_id), data_hora, lance_id)           -- RD04, TWCS
precos_leiloados_por_carta PRIMARY KEY ((carta_id, ano_mes), data_venda, leilao_id) -- RD05, data_venda DESC
vendas_por_vendedor        PRIMARY KEY ((vendedor_id, ano_mes), data_venda, leilao_id)
```

* **RD04**: `GET /historico/leiloes/{id}/lances` devolve uma partição só, já em ordem cronológica.
* **RD05**: `GET /historico/cartas/{id}/precos?meses=12` faz 12 consultas assíncronas em paralelo, uma por
  partição `(carta_id, ano_mes)`, com consistência `ONE` (RNF06), e devolve mín/máx/média/mediana para
  o usuário avaliar se o preço é justo.
* `GET /historico/vendedores/{id}/vendas?meses=1`.
* A venda é gravada nas duas tabelas desnormalizadas por um batch `LOGGED`.
* **RNF03 (nenhum lance perdido)**: se o Cassandra não confirmar a escrita, o registro vai para um outbox
  (`pendencias:historico`, lista no Redis com AOF) e é reenviado a cada 5 s. As escritas são idempotentes.

## Contexto 3 – Cartas (MongoDB) e recomendações (Neo4j)

* **RD06**: `POST/GET/PUT/DELETE /cartas`. Campos comuns obrigatórios: `modelo_carta`
  (pokemon/magic/yugioh), `nome_carta`, `estado_carta` (M, NM, SP, MP, HP, D) e `idioma` (PT, EN, JP, ES).
  `id_carta` é gerado automaticamente. **Qualquer outro campo é aceito como veio** (texto, número, lista,
  objeto). `GET /cartas/modelos` devolve os campos *sugeridos* por TCG, usados pela interface para montar
  formulários. Busca por qualquer campo dinâmico: `GET /cartas?campo=arquetipo&valor=Olhos Azuis`.
* **RD07**: nós `(:Carta {id, nome, modelo})` e arestas ponderadas `[:SIMILAR {peso}]` e
  `[:SINERGIA {peso}]`, com peso em (0, 1].
  * Arestas `SIMILAR` automáticas: ao salvar uma carta, ela é comparada com cartas do mesmo TCG pela
    similaridade de Jaccard entre palavras-chave e campos categóricos (tipo, atributo, cor, arquétipo,
    edição). A mesma carta em outro idioma/condição recebe peso 1.0.
  * Arestas manuais: `POST /cartas/{id}/relacoes {"destino_id", "tipo", "peso"}`.
  * `GET /cartas/{id}/recomendacoes?tipo=TODOS&profundidade=2` percorre caminhos de até N graus. O score
    de cada carta é o **produto dos pesos** do melhor caminho, então relações indiretas contam, mas valem
    menos.

## Escalabilidade (RNF04)

* Redis Cluster distribui as chaves em 16 384 hash slots. A hash tag `{leilao_id}` mantém um leilão num
  único nó líder (CP por leilão), e leilões diferentes se espalham pelo cluster.
* Cassandra usa Murmur3 + vnodes (consistent hashing): adicionar um nó remapeia só uma fração das partições.
* A aplicação é stateless. O encerramento é seguro com várias instâncias porque o script é atômico.

## Estrutura

```
src/main/java/br/com/leilaotcg/
  leilao/     Redis: LeilaoService, scripts Lua, job de encerramento, outbox
  historico/  Cassandra: HistoricoRepository (schema + consultas), endpoints de histórico
  carta/      MongoDB: CartaService (documentos dinâmicos), endpoints de cartas e do grafo
  grafo/      Neo4j: GrafoService (arestas ponderadas, recomendação)
  admin/      seed de dados de exemplo, status, reset
  comum/      erros da API e utilitários de dinheiro
```
