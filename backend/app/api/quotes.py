from __future__ import annotations

import sqlite3
import uuid
from typing import Annotated, Literal

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import BaseModel, Field, StringConstraints

from app.api.common import DateStr, not_found
from app.api.deps import DB
from app.core import store
from app.core.quotes import own_quotes, view

router = APIRouter(prefix="/api/quotes", tags=["quotes"])

QuoteSlot = Literal["morning", "evening", "both"]
Text = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]
Author = Annotated[str, StringConstraints(strip_whitespace=True)]


class QuoteIn(BaseModel):
    text: Text
    author: Author = ""
    slot: QuoteSlot
    start_date: DateStr = Field(description="The local date it was added; it counts from then on.")


class QuotePatch(BaseModel):
    text: Text | None = None
    author: Author | None = None
    slot: QuoteSlot | None = None
    active: bool | None = None


def _guard(request: Request, conn: sqlite3.Connection, id: str) -> dict:
    if any(q.id == id for q in request.app.state.content.quotes):
        raise HTTPException(403, "built-in quotes can't be changed")
    row = store.get(conn, "quotes", id)
    if row is None or row["deleted"]:
        raise not_found("quote not found")
    return row


@router.get("")
def list_quotes(request: Request, conn: sqlite3.Connection = DB) -> list[dict]:
    builtin = [{**q.model_dump(), "active": True} for q in request.app.state.content.quotes]
    return builtin + [view(r) for r in own_quotes(conn)]


@router.post("")
def create_quote(body: QuoteIn, conn: sqlite3.Connection = DB) -> dict:
    return view(store.upsert(conn, "quotes", str(uuid.uuid4()), {**body.model_dump(), "active": 1}))


@router.patch("/{id}")
def patch_quote(id: str, body: QuotePatch, request: Request, conn: sqlite3.Connection = DB) -> dict:
    row = _guard(request, conn, id)
    changes = body.model_dump(exclude_none=True)
    if "active" in changes:
        changes["active"] = int(changes["active"])
    keep = {k: row[k] for k in ("text", "author", "slot", "active", "start_date")}
    return view(store.upsert(conn, "quotes", id, {**keep, **changes}))


@router.delete("/{id}", status_code=204)
def delete_quote(id: str, request: Request, conn: sqlite3.Connection = DB) -> Response:
    _guard(request, conn, id)
    store.soft_delete(conn, "quotes", id)
    return Response(status_code=204)
