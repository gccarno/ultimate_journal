from __future__ import annotations

import sqlite3
import uuid

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.api.common import Slot, not_found
from app.api.deps import get_conn
from app.core import store
from app.core.prompts import custom_prompts

router = APIRouter(prefix="/api/prompts", tags=["prompts"])


class PromptIn(BaseModel):
    text: str = Field(min_length=1)
    slot: Slot
    technique: str = Field(min_length=1)


class PromptPatch(BaseModel):
    text: str | None = Field(default=None, min_length=1)
    active: bool | None = None


def _view(row: dict) -> dict:
    return {"id": row["id"], "text": row["text"], "slot": row["slot"], "technique": row["technique"],
            "builtin": False, "active": bool(row["active"])}


def _guard(request: Request, conn: sqlite3.Connection, id: str) -> dict:
    if any(p.id == id for p in request.app.state.content.prompts):
        raise HTTPException(403, "built-in prompts can't be changed")
    row = store.get(conn, "prompts", id)
    if row is None or row["deleted"]:
        raise not_found("prompt not found")
    return row


@router.get("")
def list_prompts(request: Request, slot: Slot | None = None, conn: sqlite3.Connection = Depends(get_conn)) -> list[dict]:
    builtin = [{**p.model_dump(), "active": True} for p in request.app.state.content.prompts
               if slot is None or p.slot == slot]
    return builtin + [_view(r) for r in custom_prompts(conn, slot)]


@router.post("")
def create_prompt(body: PromptIn, conn: sqlite3.Connection = Depends(get_conn)) -> dict:
    row = store.upsert(conn, "prompts", str(uuid.uuid4()), {**body.model_dump(), "active": 1})
    return _view(row)


@router.patch("/{id}")
def patch_prompt(id: str, body: PromptPatch, request: Request, conn: sqlite3.Connection = Depends(get_conn)) -> dict:
    row = _guard(request, conn, id)
    changes = body.model_dump(exclude_none=True)
    if "active" in changes:
        changes["active"] = int(changes["active"])
    keep = {k: row[k] for k in ("text", "slot", "technique", "active")}
    return _view(store.upsert(conn, "prompts", id, {**keep, **changes}))


@router.delete("/{id}", status_code=204)
def delete_prompt(id: str, request: Request, conn: sqlite3.Connection = Depends(get_conn)) -> Response:
    _guard(request, conn, id)
    store.soft_delete(conn, "prompts", id)
    return Response(status_code=204)
