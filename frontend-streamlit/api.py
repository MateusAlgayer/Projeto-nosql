"""Cliente HTTP da API do Leilão TCG (backend Quarkus)."""
from __future__ import annotations

import os
from datetime import datetime, timezone
from zoneinfo import ZoneInfo

import requests
import streamlit as st

FUSO = ZoneInfo("America/Sao_Paulo")


class ErroApi(Exception):
    def __init__(self, status: int, codigo: str, mensagem: str, corpo: dict | None = None):
        super().__init__(mensagem)
        self.status, self.codigo, self.mensagem, self.corpo = status, codigo, mensagem, corpo or {}


def base_url() -> str:
    return st.session_state.get("api_url") or os.environ.get("LEILAO_API_URL", "http://localhost:8080")


_sessao = requests.Session()


def _req(metodo: str, caminho: str, **kw):
    try:
        r = _sessao.request(metodo, base_url() + caminho, timeout=15, **kw)
    except requests.RequestException as e:
        raise ErroApi(0, "SEM_CONEXAO", f"Não foi possível falar com a API em {base_url()}: {e}") from e
    if r.status_code == 204:
        return None
    try:
        corpo = r.json()
    except ValueError:
        corpo = {"mensagem": r.text[:300]}
    if r.status_code >= 400:
        mensagem = corpo.get("mensagem") if isinstance(corpo, dict) else str(corpo)
        codigo = corpo.get("erro", "ERRO") if isinstance(corpo, dict) else "ERRO"
        raise ErroApi(r.status_code, codigo, mensagem or f"HTTP {r.status_code}", corpo if isinstance(corpo, dict) else None)
    return corpo


def get(caminho: str, **params):
    return _req("GET", caminho, params={k: v for k, v in params.items() if v not in (None, "")})


def post(caminho: str, json=None):
    return _req("POST", caminho, json=json)


def put(caminho: str, json=None):
    return _req("PUT", caminho, json=json)


def delete(caminho: str, **params):
    return _req("DELETE", caminho, params=params)


# ---------------------------------------------------------------- formatação

def brl(valor) -> str:
    if valor is None:
        return "—"
    s = f"{float(valor):,.2f}"
    return "R$ " + s.replace(",", "X").replace(".", ",").replace("X", ".")


def data_hora(valor) -> str:
    """Aceita epoch em ms ou string ISO-8601."""
    if valor is None:
        return "—"
    if isinstance(valor, (int, float)):
        dt = datetime.fromtimestamp(valor / 1000, tz=timezone.utc)
    else:
        dt = datetime.fromisoformat(str(valor).replace("Z", "+00:00"))
    return dt.astimezone(FUSO).strftime("%d/%m/%Y %H:%M:%S")


def cronometro(ms: int) -> str:
    s = max(0, int(ms) // 1000)
    h, resto = divmod(s, 3600)
    m, s = divmod(resto, 60)
    return f"{h:d}:{m:02d}:{s:02d}" if h else f"{m:02d}:{s:02d}"


ICONE_TCG = {"magic": "🧙", "pokemon": "⚡", "yugioh": "🐉"}
NOME_TCG = {"magic": "Magic", "pokemon": "Pokémon", "yugioh": "Yu-Gi-Oh!"}


def mostrar_erro(e: ErroApi):
    if e.status == 0:
        st.error(e.mensagem, icon="🔌")
    elif e.status == 409:
        st.warning(e.mensagem, icon="⚠️")
    else:
        st.error(f"{e.mensagem} ({e.codigo})", icon="❌")
