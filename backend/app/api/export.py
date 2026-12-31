from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Body, HTTPException, Request
from fastapi.responses import Response

from app.api.common import DateQuery, public
from app.api.deps import DB
from app.core import clock, store
from app.core.content import Content
from app.core.backup import validate_row
from app.core.export import render_markdown

router = APIRouter(prefix="/api", tags=["export"])
EXPORT_TABLES = ("entries", "habits", "checkins", "thought_records", "prompts", "worksheets", "quotes",
                 "weekly_reviews")


def markdown(conn: sqlite3.Connection, content: Content, start: str, end: str) -> str:
    rng = ("date BETWEEN ? AND ?", (start, end))
    return render_markdown(
        start, end,
        entries=store.list_rows(conn, "entries", *rng, order="date"),
        habits=store.list_rows(conn, "habits"),  # archived included
        checkins=store.list_rows(conn, "checkins", *rng, order="date"),
        thoughts=store.list_rows(conn, "thought_records", *rng, order="date, created_at"),
        distortions={d.id: d.name for d in content.distortions},
        exported_at=clock.now_iso(),
        worksheets=store.list_rows(conn, "worksheets", *rng, order="date, created_at"),
        templates={w.id: w for w in content.worksheets},
    )


@router.get("/export/markdown")
def export_markdown(start: DateQuery, end: DateQuery, request: Request,
                    conn: sqlite3.Connection = DB) -> Response:
    text = markdown(conn, request.app.state.content, start, end)
    return Response(text, media_type="text/markdown; charset=utf-8",
                    headers={"Content-Disposition": f'attachment; filename="journal_{start}_{end}.md"'})


@router.get("/export/json")
def export_json(conn: sqlite3.Connection = DB) -> dict:
    out: dict = {"version": 1, "exported_at": clock.now_iso()}
    for t in EXPORT_TABLES:
        out[t] = [public(r) for r in store.list_rows(conn, t, order="created_at, id")]
    return out


@router.post("/import/json")
def import_json(request: Request, dump: dict = Body(...), conn: sqlite3.Connection = DB) -> dict:
    if dump.get("version") != 1:
        raise HTTPException(422, "unsupported backup version (expected 1)")
    counts = {}
    try:
        for t in EXPORT_TABLES:
            rows = dump.get(t) or []
            if not isinstance(rows, list):
                raise ValueError(f"{t} must be a list")
            for row in rows:
                store.restore(conn, t, validate_row(t, row, request.app.state.content))
            counts[t] = len(rows)
    except (ValueError, KeyError, TypeError, sqlite3.Error) as e:
        raise HTTPException(422, f"invalid backup: {e}") from None
    return {"imported": counts}
