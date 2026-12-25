from __future__ import annotations

import sqlite3
import uuid
from typing import Any

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import BaseModel, Field

from app.api.common import DateQuery, DateStr, not_found, public
from app.api.deps import DB
from app.core import store
from app.core.content import WorksheetTemplate

router = APIRouter(prefix="/api", tags=["worksheets"])


class WorksheetIn(BaseModel):
    template_id: str = Field(min_length=1)
    date: DateStr
    entry_id: str | None = None
    answers: dict[str, Any] = Field(default_factory=dict)


class AnswersIn(BaseModel):
    answers: dict[str, Any]


def _checked(request: Request, template_id: str, answers: dict[str, Any]) -> WorksheetTemplate:
    template = request.app.state.content.worksheet(template_id)
    if template is None:
        raise HTTPException(422, f"unknown worksheet: {template_id}")
    unknown = set(answers) - {f.id for f in template.fields}
    if unknown:
        raise HTTPException(422, f"unknown answers: {sorted(unknown)}")
    try:
        template.check(answers)
    except ValueError as e:
        raise HTTPException(422, str(e)) from None
    return template


def _row(conn: sqlite3.Connection, id: str) -> dict:
    row = store.get(conn, "worksheets", id)
    if row is None or row["deleted"]:
        raise not_found("worksheet not found")
    return row


@router.get("/worksheet-templates")
def templates(request: Request) -> list[dict]:
    return [w.model_dump() for w in request.app.state.content.worksheets]


@router.post("/worksheets")
def create(body: WorksheetIn, request: Request, conn: sqlite3.Connection = DB) -> dict:
    _checked(request, body.template_id, body.answers)
    return public(store.upsert(conn, "worksheets", str(uuid.uuid4()), body.model_dump()))


@router.put("/worksheets/{id}")
def update(id: str, body: AnswersIn, request: Request, conn: sqlite3.Connection = DB) -> dict:
    row = _row(conn, id)
    template = _checked(request, row["template_id"], body.answers)
    known = {f.id for f in template.fields}
    # Answers to fields that only a newer version knows survive an edit made here.
    newer = {k: v for k, v in row["answers"].items() if k not in known}
    return public(store.upsert(conn, "worksheets", id, {
        "date": row["date"], "template_id": row["template_id"], "answers": {**newer, **body.answers}}))


@router.get("/worksheets")
def list_worksheets(start: DateQuery, end: DateQuery, conn: sqlite3.Connection = DB) -> list[dict]:
    rows = store.list_rows(conn, "worksheets", "date BETWEEN ? AND ?", (start, end), order="date, created_at")
    return [public(r) for r in rows]


@router.get("/worksheets/{id}")
def get_worksheet(id: str, conn: sqlite3.Connection = DB) -> dict:
    return public(_row(conn, id))


@router.delete("/worksheets/{id}", status_code=204)
def delete(id: str, conn: sqlite3.Connection = DB) -> Response:
    _row(conn, id)
    store.soft_delete(conn, "worksheets", id)
    return Response(status_code=204)
