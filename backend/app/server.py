"""`uv run journal`: load backend/.env, then serve the app (and the built frontend)."""

from __future__ import annotations

import os
from pathlib import Path

import uvicorn

ENV_FILE = Path(__file__).resolve().parents[1] / ".env"


def load_env_file(path: Path) -> None:
    """Set KEY=value lines from `path` unless the variable is already set (the environment wins)."""
    if not path.is_file():
        return
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = (p.strip() for p in line.split("=", 1))
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        os.environ.setdefault(key, value)


def server_options() -> dict:
    return {"host": os.environ.get("JOURNAL_HOST", "127.0.0.1"),
            "port": int(os.environ.get("JOURNAL_PORT", "8000"))}


def main() -> None:
    load_env_file(ENV_FILE)
    opts = server_options()
    print(f"Ultimate Journal: http://localhost:{opts['port']}")
    uvicorn.run("app.main:create_app", factory=True, **opts)
