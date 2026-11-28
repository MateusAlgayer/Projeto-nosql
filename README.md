# Leilão TCG – Persistência Poliglota com NoSQL

E-commerce de leilão de cartas colecionáveis (Pokémon, Magic, Yu-Gi-Oh!) que usa as **quatro famílias
NoSQL**, cada uma no padrão de acesso em que funciona melhor:

| Família | Banco | Responsabilidade |
|---|---|---|
| Chave-Valor | **Redis** | Leilão ativo: estado, lances atômicos, ranking em tempo real |
| Wide-Column | **Cassandra** | Histórico imutável de lances, preços e vendas (5 anos) |
| Documento | **MongoDB** | Catálogo de cartas com campos livres por TCG |
| Grafo | **Neo4j** | Similaridade e sinergia entre cartas (recomendações) |

```
.
├── projeto-final-nosql/   backend: API REST em Quarkus (Java 25) + docker-compose dos bancos
├── frontend-streamlit/    frontend: interface em Streamlit (Python)
└── run.sh                 script auxiliar para subir tudo
```

Detalhes de cada parte: [backend](projeto-final-nosql/README.md) · [frontend](frontend-streamlit/README.md).

---

## Como rodar

### Pré-requisitos

* **Docker** com o plugin `compose`
* **Java 25** (o Maven vem pelo wrapper `mvnw`)
* **Python 3.10+**
* `curl`

### Jeito rápido

```bash
./run.sh
```

O script sobe os quatro bancos, inicia a API, popula os dados de exemplo (se os bancos estiverem vazios)
e abre o frontend. `Ctrl+C` encerra a API e o frontend; os containers continuam de pé.

| Endereço | O que é |
|---|---|
| http://localhost:8502 | Frontend |
| http://localhost:8080/q/swagger-ui | Documentação interativa da API |
| http://localhost:8080/q/health | Saúde da API e dos 4 bancos |
| http://localhost:7474 | Neo4j Browser (`neo4j` / `leilaotcg123`) |

Outros comandos:

```bash
./run.sh infra      # só os bancos
./run.sh backend    # só a API (live reload do Quarkus, em primeiro plano)
./run.sh frontend   # só o Streamlit
./run.sh seed       # popula os dados de exemplo
./run.sh test       # testes unitários do backend
./run.sh stop       # para os containers (mantém os dados)
./run.sh reset      # para os containers e apaga os volumes
```

O log da API, quando iniciada pelo `./run.sh`, fica em `.backend.log`.

### Passo a passo manual

```bash
# 1. Bancos
cd projeto-final-nosql
docker compose up -d --wait              # o Cassandra leva ~1 min na primeira vez

# 2. API (outro terminal)
./mvnw quarkus:dev                       # http://localhost:8080
curl -X POST localhost:8080/admin/seed   # dados de exemplo nos 4 bancos

# 3. Frontend (outro terminal)
cd ../frontend-streamlit
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/streamlit run app.py           # http://localhost:8502
```

Não há login: o **ID de usuário** na barra lateral do frontend define quem você está simulando. Para
ver uma disputa, abra duas abas com IDs diferentes e dê lances na mesma sala.

---

## Arquitetura

### Visão geral

```mermaid
flowchart LR
    U([Usuário]) --> FE

    subgraph FE[Frontend · Streamlit]
        P[Páginas<br/>leilões · sala · catálogo<br/>carta · histórico]
        C[api.py<br/>cliente HTTP]
        P --> C
    end

    C -- REST/JSON --> API

    subgraph API[Backend · Quarkus]
        LR[LeilaoResource] --> LS[LeilaoService]
        J[EncerramentoJob<br/>a cada 500 ms] --> LS
        O[Outbox<br/>PendenciasHistorico] 
        HR[HistoricoResource] --> HRep[HistoricoRepository]
        CR[CartaResource] --> CS[CartaService]
        CS --> GS[GrafoService]
        AR[AdminResource<br/>seed · status · reset]
    end

    LS -- "scripts Lua<br/>(atômicos)" --> R[(Redis<br/>Chave-Valor)]
    LS -- venda / lances --> HRep
    HRep -- falha --> O
    O -- retry 5 s --> HRep
    O -. lista com AOF .-> R
    HRep -- "QUORUM / ONE" --> CA[(Cassandra<br/>Wide-Column)]
    CS --> M[(MongoDB<br/>Documento)]
    GS -- Cypher --> N[(Neo4j<br/>Grafo)]
```

A API é **stateless**: todo o estado vive nos bancos, então dá para rodar várias instâncias atrás de um
balanceador. O encerramento de leilões continua seguro com várias instâncias porque só o script Lua
decide quem encerra.

### Ciclo de vida de um lance

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuário
    participant F as Streamlit
    participant A as API Quarkus
    participant R as Redis
    participant C as Cassandra

    U->>F: Dá lance de R$ 150
    F->>A: POST /leiloes/{id}/lances
    A->>R: EVALSHA dar_lance.lua
    Note over R: Valida ativo, lance mínimo,<br/>vendedor e líder atual.<br/>Atualiza estado, ranking<br/>e soma 2 s ao cronômetro.
    R-->>A: aceito + novo estado
    A->>C: INSERT lances_por_leilao (QUORUM)
    alt Cassandra indisponível
        A->>R: RPUSH pendencias:historico (outbox)
    end
    A-->>F: 201 Created
    F-->>U: Ranking e cronômetro atualizados

    loop a cada 500 ms
        A->>R: ZRANGEBYSCORE leiloes:ativos (vencidos)
        A->>R: EVALSHA encerrar_leilao.lua
        R-->>A: vendido para o líder
        A->>C: BATCH LOGGED precos_por_carta + vendas_por_vendedor
    end
```

### Modelo de dados

```mermaid
flowchart TB
    subgraph Redis
        E["leilao:{id}:estado<br/><i>Hash</i>"]
        RK["leilao:{id}:ranking<br/><i>Sorted Set · score = valor</i>"]
        LL["leilao:{id}:lances<br/><i>Hash</i>"]
        AT["leiloes:ativos<br/><i>Sorted Set · score = encerra_em</i>"]
        EA["cartas:em_alta:AAAA-MM-DD<br/><i>Sorted Set · TTL 2 dias</i>"]
    end

    subgraph Cassandra[Cassandra · keyspace leilao_tcg]
        T1["lances_por_leilao<br/>PK ((leilao_id), data_hora, lance_id)"]
        T2["precos_leiloados_por_carta<br/>PK ((carta_id, ano_mes), data_venda, leilao_id)"]
        T3["vendas_por_vendedor<br/>PK ((vendedor_id, ano_mes), data_venda, leilao_id)"]
    end

    subgraph MongoDB
        D["cartas<br/>{id_carta, modelo_carta, nome_carta,<br/>estado_carta, idioma, ...campos livres}"]
    end

    subgraph Neo4j
        A1((Carta)) -- "SIMILAR {peso}" --> A2((Carta))
        A2 -- "SINERGIA {peso}" --> A3((Carta))
    end

    E -. carta_id .-> D
    T2 -. carta_id .-> D
    D -. id .-> A1
```

As ligações entre bancos são apenas por ID: cada banco é dono dos seus dados e a aplicação compõe as
respostas.

---

## Principais técnicas

### Redis: concorrência no leilão ativo

* **Scripts Lua atômicos** ([`dar_lance.lua`](projeto-final-nosql/src/main/resources/lua/dar_lance.lua),
  [`encerrar_leilao.lua`](projeto-final-nosql/src/main/resources/lua/encerrar_leilao.lua)): ler, validar
  e gravar acontecem numa única operação. Não há condição de corrida entre dois lances simultâneos e os
  lances de um leilão têm ordem total. Teste local: 500 lances concorrentes no mesmo leilão em ~0,7 s,
  sem perdas.
* **Relógio único**: o cronômetro usa o `TIME` do próprio Redis, não o relógio de cada instância da API.
* **Sorted Sets**: o ranking de lances fica ordenado na escrita (O(log N)), e o top 10 sai com um
  `ZRANGE ... REV`. O mesmo recurso indexa os leilões por horário de encerramento e as cartas em alta.
* **Hash tags `{id}`**: todas as chaves de um leilão caem no mesmo slot do Redis Cluster, o que permite
  scripts multi-chave e espalha leilões diferentes pelos nós.
* **Soft close**: cada lance aceito soma 2 s ao cronômetro, o que evita o "lance no último segundo".

### Cassandra: histórico em escala

* **Modelagem query-first**: uma tabela desnormalizada por consulta; cada leitura atinge uma partição.
* **Buckets por mês** (`ano_mes` na chave de partição): limita o tamanho das partições. A consulta de
  preços dos últimos 12 meses faz 12 leituras assíncronas em paralelo e calcula mín/máx/média/mediana.
* **Consistência ajustável**: escrita em `QUORUM` (nenhum lance perdido) e leitura de preços em `ONE`
  (mais disponibilidade). Em produção, `NetworkTopologyStrategy` com RF=3.
* **TTL de 5 anos** e compactação `TimeWindowCompactionStrategy` para dados de série temporal.
* **Batch `LOGGED`** para gravar a mesma venda nas duas tabelas desnormalizadas.

### Confiabilidade entre bancos

* **Outbox transacional**: se o Cassandra não confirmar uma escrita, o registro vai para uma lista no
  Redis (persistida com AOF) e é reenviado a cada 5 s. As escritas são idempotentes, então reenviar não
  duplica dados.

### MongoDB: schema-on-read

* Só os campos comuns são validados (`modelo_carta`, `nome_carta`, `estado_carta`, `idioma`); qualquer
  outro campo é aceito como veio (texto, número, lista, objeto). Cada TCG tem atributos próprios sem
  migração de schema.
* `GET /cartas/modelos` devolve os campos *sugeridos* por TCG, usados pelo frontend para montar os
  formulários dinamicamente. A busca funciona por qualquer campo: `GET /cartas?campo=arquetipo&valor=...`.

### Neo4j: recomendações ponderadas

* Arestas **`SIMILAR`** criadas automaticamente ao salvar uma carta, com peso pela **similaridade de
  Jaccard** entre palavras-chave e atributos categóricos. Arestas **`SINERGIA`** são cadastradas
  manualmente.
* A recomendação percorre caminhos de até N graus. O score é o **produto dos pesos** do melhor caminho:
  relações indiretas contam, mas valem menos.

### Escalabilidade

| Banco | Como escala |
|---|---|
| Redis | Cluster com 16 384 hash slots; cada leilão fica num nó (consistência forte por leilão) |
| Cassandra | Consistent hashing (Murmur3 + vnodes); adicionar um nó remapeia só parte das partições |
| MongoDB | Replica set; sharding por `id_carta` se o catálogo crescer |
| API | Stateless, escala horizontalmente |

---

## Stack

| Camada | Tecnologias |
|---|---|
| Backend | Java 25, Quarkus 4 (REST, Jackson, Scheduler, SmallRye OpenAPI e Health), clientes Redis, Cassandra, MongoDB e Neo4j |
| Frontend | Python, Streamlit, Requests, Pandas, Altair |
| Infraestrutura | Docker Compose: Redis 8, Cassandra 5, MongoDB 8, Neo4j 5 |
