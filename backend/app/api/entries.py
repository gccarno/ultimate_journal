from __future__ import annotations

import sqlite3

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.api.common import DatePath, DateQuery, Slot, not_found, public
from app.api.deps import DB
from app.core import store
from app.core.prompts import candidates, last_used
from app.core.quotes import quote_for
from app.core.rotation import pick_prompt

router = APIRouter(prefix="/api", tags=["entries"])
SLOTS = ("morning", "evening")


class EntryIn(BaseModel):
    mood: int | None = Field(default=None, ge=1, le=10)
    prompt_id: str | None = None
    prompt_text: str | None = None
    fields: dict[str, str] = Field(default_factory=dict)


def _entry(conn: sqlite3.Connection, date: str, slot: str) -> dict | None:
    row = store.get(conn, "entries", f"{date}_{slot}")
    return None if row is None or row["deleted"] else public(row)


@router.get("/days/{date}")
def get_day(date: DatePath, request: Request, conn: sqlite3.Connection = DB) -> dict:
    content = request.app.state.content
    out: dict = {"date": date, "suggested": {}, "quotes": {}}
    for slot in SLOTS:
        e = _entry(conn, date, slot)
        out[slot] = e
        sug = None if e else pick_prompt(candidates(conn, content, slot), last_used(conn, slot), date)
        out["suggested"][slot] = sug.model_dump() if sug else None
        out["quotes"][slot] = quote_for(conn, content.quotes, slot, date)
    return out


@router.put("/entries/{date}/{slot}")
def save_entry(date: DatePath, slot: Slot, body: EntryIn, conn: sqlite3.Connection = DB) -> dict:
    existing = _entry(conn, date, slot)
    if existing:
        prompt_id, prompt_text = existing["prompt_id"], existing["prompt_text"]
    else:
        if not body.prompt_id or not body.prompt_text:
            raise HTTPException(422, "prompt_id and prompt_text are required when creating an entry")
        prompt_id, prompt_text = body.prompt_id, body.prompt_text
    row = store.upsert(conn, "entries", f"{date}_{slot}", {
        "date": date, "slot": slot, "mood": body.mood, "prompt_id": prompt_id,
        "prompt_text": prompt_text, "fields": body.fields})
    return public(row)


@router.delete("/entries/{date}/{slot}", status_code=204)
def delete_entry(date: DatePath, slot: Slot, conn: sqlite3.Connection = DB) -> Response:
    if not _entry(conn, date, slot):
        raise not_found("entry not found")
    store.soft_delete(conn, "entries", f"{date}_{slot}")
    return Response(status_code=204)


@router.get("/entries")
def list_entries(start: DateQuery, end: DateQuery, conn: sqlite3.Connection = DB) -> list[dict]:
    rows = store.list_rows(conn, "entries", "date BETWEEN ? AND ?", (start, end), order="date, slot DESC")  # "morning" > "evening"
    return [public(r) for r in rows]
