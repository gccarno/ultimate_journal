"""FastAPI app. Dev: `uv run uvicorn app.main:create_app --factory --reload`; Vite proxies /api."""

from __future__ import annotations

import os
import threading
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from pathlib import Path

import httpx

from urllib.parse import urlsplit

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, JSONResponse
from fastapi.middleware.trustedhost import TrustedHostMiddleware

from app.api import cloud, entries, export, habits, insights, prompts, quotes, reviews, thoughts, worksheets
from app.cloud.service import CloudService
from app.core import claude
from app.core.content import load_content
from app.core.db import Database

REPO_ROOT = Path(__file__).resolve().parents[2]


def create_app(content_dir: Path | None = None, db_path: Path | str | None = None,
               static_dir: Path | None = None, cloud_http: httpx.Client | None = None) -> FastAPI:
    content_dir = Path(content_dir or os.environ.get("JOURNAL_CONTENT", REPO_ROOT / "content"))
    db_path = db_path or os.environ.get("JOURNAL_DB", REPO_ROOT / "data" / "journal.db")
    static_dir = Path(static_dir or REPO_ROOT / "frontend" / "dist")

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        app.state.cloud.start()
        yield
        app.state.cloud.stop()

    app = FastAPI(title="Ultimate Journal", lifespan=lifespan)
    hosts = [h.strip() for h in os.environ.get("JOURNAL_ALLOWED_HOSTS", "127.0.0.1,localhost").split(",") if h.strip()]
    app.add_middleware(TrustedHostMiddleware, allowed_hosts=hosts)

    @app.middleware("http")
    async def same_origin_writes(request: Request, call_next):
        """Refuse state-changing requests sent by another site open in the same browser
        (e.g. one trying to bind the journal to its own cloud account)."""
        if request.method not in ("GET", "HEAD", "OPTIONS"):
            origin = request.headers.get("origin")
            site = request.headers.get("sec-fetch-site")
            if (site and site not in ("same-origin", "none")) or (
                    origin and urlsplit(origin).netloc != request.headers.get("host")):
                return JSONResponse({"detail": "Cross-site request refused"}, status_code=403)
        return await call_next(request)

    app.state.db = Database(db_path)
    app.state.db.init()
    app.state.content = load_content(content_dir)
    app.state.cloud = CloudService.from_env(app.state.db, cloud_http)

    app.state.ask_claude = claude.ask  # replaced in tests
    app.state.review_lock = threading.Lock()
    app.state.review_skill = REPO_ROOT / ".claude" / "skills" / "week-review" / "SKILL.md"

    @app.get("/api/health")
    def health() -> dict:
        return {"ok": True}

    for r in (entries.router, prompts.router, habits.router, thoughts.router, export.router, insights.router,
              worksheets.router, quotes.router, reviews.router, cloud.router):
        app.include_router(r)

    if (static_dir / "index.html").is_file():
        _serve_frontend(app, static_dir)

    return app


def _serve_frontend(app: FastAPI, static_dir: Path) -> None:
    """Serve the built SPA: real files as-is, any other non-API path gets index.html (client routing)."""
    root = static_dir.resolve()

    @app.get("/{path:path}", include_in_schema=False)
    def spa(path: str) -> FileResponse:
        if path.startswith("api/") or path == "api":
            raise HTTPException(404)
        file = (root / path).resolve()
        if path and file.is_file() and file.is_relative_to(root):
            return FileResponse(file)
        return FileResponse(root / "index.html")

