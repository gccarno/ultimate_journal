from __future__ import annotations

import sqlite3
import uuid

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.api.common import DateQuery, DateStr, not_found, public
from app.api.deps import get_conn
from app.core import store

router = APIRouter(prefix="/api", tags=["thoughts"])


class Emotion(BaseModel):
    name: str = Field(min_length=1)
    before: int = Field(ge=0, le=100)
    after: int | None = Field(default=None, ge=0, le=100)


class ThoughtIn(BaseModel):
    date: DateStr
    entry_id: str | None = None
    situation: str = ""
    automatic_thought: str
    emotions: list[Emotion] = Field(default_factory=list)
    distortions: list[str] = Field(default_factory=list)
    evidence_for: str = ""
    evidence_against: str = ""
    balanced_thought: str = ""


def _values(body: ThoughtIn, request: Request) -> dict:
    known = set(request.app.state.content.distortion_ids)
    unknown = [d for d in body.distortions if d not in known]
    if unknown:
        raise HTTPException(422, f"unknown thinking traps: {unknown}")
    return body.model_dump()


def _record(conn: sqlite3.Connection, id: str) -> dict:
    row = store.get(conn, "thought_records", id)
    if row is None or row["deleted"]:
        raise not_found("thought record not found")
    return row


@router.get("/distortions")
def distortions(request: Request) -> list[dict]:
    return [d.model_dump() for d in request.app.state.content.distortions]


@router.post("/thought-records")
def create(body: ThoughtIn, request: Request, conn: sqlite3.Connection = Depends(get_conn)) -> dict:
    return public(store.upsert(conn, "thought_records", str(uuid.uuid4()), _values(body, request)))


@router.put("/thought-records/{id}")
def update(id: str, body: ThoughtIn, request: Request, conn: sqlite3.Connection = Depends(get_conn)) -> dict:
    _record(conn, id)
    return public(store.upsert(conn, "thought_records", id, _values(body, request)))


@router.get("/thought-records")
def list_records(start: DateQuery, end: DateQuery, conn: sqlite3.Connection = Depends(get_conn)) -> list[dict]:
    rows = store.list_rows(conn, "thought_records", "date BETWEEN ? AND ?", (start, end), order="date, created_at")
    return [public(r) for r in rows]


@router.get("/thought-records/{id}")
def get_record(id: str, conn: sqlite3.Connection = Depends(get_conn)) -> dict:
    return public(_record(conn, id))


@router.delete("/thought-records/{id}", status_code=204)
def delete(id: str, conn: sqlite3.Connection = Depends(get_conn)) -> Response:
    _record(conn, id)
    store.soft_delete(conn, "thought_records", id)
    return Response(status_code=204)
