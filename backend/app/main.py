"""FastAPI app. Dev: `uv run uvicorn app.main:create_app --factory --reload`; Vite proxies /api."""

from __future__ import annotations

import os
from pathlib import Path

from fastapi import FastAPI
from fastapi.middleware.trustedhost import TrustedHostMiddleware

from app.api import entries, export, habits, insights, prompts, thoughts
from app.core.content import load_content
from app.core.db import Database

REPO_ROOT = Path(__file__).resolve().parents[2]


def create_app(content_dir: Path | None = None, db_path: Path | str | None = None,
               static_dir: Path | None = None) -> FastAPI:
    content_dir = Path(content_dir or os.environ.get("JOURNAL_CONTENT", REPO_ROOT / "content"))
    db_path = db_path or os.environ.get("JOURNAL_DB", REPO_ROOT / "data" / "journal.db")
    static_dir = Path(static_dir or REPO_ROOT / "frontend" / "dist")

    app = FastAPI(title="Ultimate Journal")
    hosts = [h.strip() for h in os.environ.get("JOURNAL_ALLOWED_HOSTS", "127.0.0.1,localhost").split(",") if h.strip()]
    app.add_middleware(TrustedHostMiddleware, allowed_hosts=hosts)

    app.state.db = Database(db_path)
    app.state.db.init()
    app.state.content = load_content(content_dir)

    @app.get("/api/health")
    def health() -> dict:
        return {"ok": True}

    for r in (entries.router, prompts.router, habits.router, thoughts.router, export.router, insights.router):
        app.include_router(r)

    return app

