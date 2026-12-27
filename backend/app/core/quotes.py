"""The quote shown with a check-in. Pure and deterministic so the Android app (`core/Quotes.kt`) shows the same one."""

from __future__ import annotations

import sqlite3
from datetime import date as Date

from pydantic import BaseModel

from app.core import store
from app.core.content import Quote

_EPOCH = Date(1970, 1, 1)


class OwnQuote(BaseModel):
    """One the user added. It counts from `start_date`, so adding one never changes an earlier day."""
    id: str
    start_date: str
    created_at: str


def pick_quote(builtin: list[str], own: list[OwnQuote], date: str) -> str | None:
    """The id of the quote for `date`: one added that day, else the next in turn."""
    mine = sorted((q for q in own if q.start_date <= date), key=lambda q: (q.start_date, q.created_at, q.id))
    if mine and mine[-1].start_date == date:
        return mine[-1].id
    pool = builtin + [q.id for q in mine]
    return pool[(Date.fromisoformat(date) - _EPOCH).days % len(pool)] if pool else None


def view(row: dict) -> dict:
    return {"id": row["id"], "text": row["text"], "author": row["author"], "source": "", "slot": row["slot"],
            "builtin": False, "active": bool(row["active"])}


def own_quotes(conn: sqlite3.Connection) -> list[dict]:
    return store.list_rows(conn, "quotes", order="created_at, id")


def quote_for(conn: sqlite3.Connection, quotes: list[Quote], slot: str, date: str) -> dict | None:
    builtin = {q.id: {**q.model_dump(), "active": True} for q in quotes if q.slot == slot}
    own = {r["id"]: r for r in own_quotes(conn) if r["active"] and r["slot"] in (slot, "both")}
    id = pick_quote(list(builtin), [OwnQuote(**{k: r[k] for k in OwnQuote.model_fields}) for r in own.values()], date)
    if id is None:
        return None
    return view(own[id]) if id in own else builtin[id]
