#!/usr/bin/env bash
# Sobe o Leilão TCG inteiro em modo de desenvolvimento.
#
#   ./run.sh            bancos + backend + seed + frontend (Ctrl+C encerra backend e frontend)
#   ./run.sh infra      só os 4 bancos (Docker)
#   ./run.sh backend    só a API Quarkus (em primeiro plano)
#   ./run.sh frontend   só o Streamlit (em primeiro plano)
#   ./run.sh seed       popula os bancos com dados de exemplo
#   ./run.sh test       testes unitários do backend
#   ./run.sh stop       para os containers (os dados ficam nos volumes)
#   ./run.sh reset      para os containers e APAGA os volumes
set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACK="$RAIZ/projeto-final-nosql"
FRONT="$RAIZ/frontend-streamlit"
API="${LEILAO_API_URL:-http://localhost:8080}"
LOG_BACK="$RAIZ/.backend.log"

info() { printf '\033[1;33m==>\033[0m %s\n' "$*"; }
erro() { printf '\033[1;31mERRO:\033[0m %s\n' "$*" >&2; exit 1; }

precisa() { command -v "$1" > /dev/null || erro "'$1' não encontrado. $2"; }

checar_java() {
    precisa java "Instale o JDK 25."
    local versao
    versao=$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)
    [[ "${versao:-0}" -ge 25 ]] || erro "Java 25+ necessário (encontrado: ${versao:-desconhecido})."
}

infra() {
    precisa docker "Instale o Docker com o plugin compose."
    info "Subindo Redis, Cassandra, MongoDB e Neo4j (o Cassandra leva ~1 min na primeira vez)..."
    docker compose -f "$BACK/docker-compose.yml" up -d --wait
}

venv() {
    precisa python3 "Instale o Python 3.10+."
    if [[ ! -x "$FRONT/.venv/bin/streamlit" ]]; then
        info "Criando ambiente virtual do frontend..."
        python3 -m venv "$FRONT/.venv"
        "$FRONT/.venv/bin/pip" install -q -r "$FRONT/requirements.txt"
    fi
}

esperar_api() {
    info "Aguardando a API em $API (log: $LOG_BACK)..."
    for _ in $(seq 1 180); do
        curl -fs "$API/q/health/ready" > /dev/null 2>&1 && return 0
        kill -0 "$1" 2> /dev/null || erro "O backend parou. Veja $LOG_BACK"
        sleep 1
    done
    erro "A API não respondeu em 3 min. Veja $LOG_BACK"
}

seed() {
    precisa curl "Instale o curl."
    local codigo
    codigo=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$API/admin/seed")
    case "$codigo" in
        200) info "Dados de exemplo criados." ;;
        409) info "Bancos já populados; seed ignorado." ;;
        *) erro "Seed falhou (HTTP $codigo)." ;;
    esac
}

backend() { checar_java; cd "$BACK" && exec ./mvnw quarkus:dev; }
frontend() { venv; cd "$FRONT" && LEILAO_API_URL="$API" exec .venv/bin/streamlit run app.py; }

tudo() {
    checar_java
    precisa curl "Instale o curl."
    infra
    venv

    info "Iniciando o backend Quarkus..."
    (cd "$BACK" && ./mvnw -q quarkus:dev -Dquarkus.console.enabled=false > "$LOG_BACK" 2>&1) &
    local pid=$!
    trap 'info "Encerrando o backend..."; kill $pid 2> /dev/null; wait $pid 2> /dev/null || true' EXIT INT TERM
    esperar_api "$pid"
    seed

    info "Pronto!"
    echo "    Frontend:   http://localhost:8502"
    echo "    Swagger UI: $API/q/swagger-ui"
    echo "    Neo4j:      http://localhost:7474 (neo4j / leilaotcg123)"
    cd "$FRONT" && LEILAO_API_URL="$API" .venv/bin/streamlit run app.py
}

case "${1:-}" in
    "") tudo ;;
    infra) infra ;;
    backend) backend ;;
    frontend) frontend ;;
    seed) seed ;;
    test) checar_java; cd "$BACK" && ./mvnw test ;;
    stop) docker compose -f "$BACK/docker-compose.yml" down ;;
    reset) docker compose -f "$BACK/docker-compose.yml" down -v ;;
    *) sed -n '2,11p' "$0"; exit 1 ;;
esac
