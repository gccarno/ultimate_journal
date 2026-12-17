from __future__ import annotations

import sqlite3
import uuid
from typing import Literal

from fastapi import APIRouter, HTTPException, Response
from pydantic import BaseModel, Field, model_validator

from app.api.common import DatePath, DateQuery, DateStr, not_found, public
from app.api.deps import DB
from app.core import store
from app.core.habits import (SWATCHES, HabitSpec, completion_grid, current_streak, has_goal, is_met, recent_total,
                             week_progress)

router = APIRouter(prefix="/api", tags=["habits"])


Swatch = Literal[SWATCHES]  # type: ignore[valid-type]


class HabitIn(BaseModel):
    name: str = Field(min_length=1)
    kind: Literal["boolean", "numeric"]
    unit: str | None = None
    target: float | None = Field(default=None, ge=0)  # optional: a numeric habit without one is tracking only
    frequency: Literal["daily", "weekly"]
    per_week: int | None = Field(default=None, ge=0, le=7)
    start_date: DateStr
    sort: int = 0
    polarity: Literal["good", "bad"] = "good"
    color: Swatch | None = None  # None: the polarity default (good green, bad red)

    @model_validator(mode="after")
    def _combined(self):
        if self.polarity == "good" and self.target is not None and self.target <= 0:
            raise ValueError("a target must be more than 0")  # a bad habit's limit may be 0
        if self.frequency == "weekly":
            if self.per_week is None:
                raise ValueError("weekly habits need per_week")
            lo, hi = (1, 7) if self.polarity == "good" else (0, 6)  # bad: most slip days allowed
            if not lo <= self.per_week <= hi:
                raise ValueError(f"per_week must be {lo}-{hi}")
        return self


class HabitPatch(BaseModel):
    name: str | None = Field(default=None, min_length=1)
    unit: str | None = None
    target: float | None = Field(default=None, ge=0)
    frequency: Literal["daily", "weekly"] | None = None
    per_week: int | None = Field(default=None, ge=0, le=7)
    polarity: Literal["good", "bad"] | None = None
    color: Swatch | None = None
    start_date: DateStr | None = None
    sort: int | None = None
    archived: bool | None = None
    model_config = {"extra": "forbid"}  # kind can't change: it would reinterpret past values


class CheckinIn(BaseModel):
    value: float = Field(ge=0)


_EDITABLE = ("name", "kind", "unit", "target", "frequency", "per_week", "start_date", "archived", "sort",
             "polarity", "color")


def _spec(h: dict) -> HabitSpec:
    return HabitSpec(kind=h["kind"], target=h["target"], frequency=h["frequency"],
                     per_week=h["per_week"], start_date=h["start_date"], polarity=h["polarity"])


def _values(conn: sqlite3.Connection, habit_id: str) -> dict[str, float]:
    return {r["date"]: r["value"] for r in store.list_rows(conn, "checkins", "habit_id = ?", (habit_id,))}


def _view(conn: sqlite3.Connection, h: dict, date: str) -> dict:
    spec, values = _spec(h), _values(conn, h["id"])
    v = values.get(date)
    return {**public(h), "archived": bool(h["archived"]), "value_today": v, "met_today": is_met(spec, v),
            "streak": current_streak(spec, values, date), "week": list(week_progress(spec, values, date)),
            "has_goal": has_goal(spec), "total_7d": recent_total(values, date)}


def _habit(conn: sqlite3.Connection, id: str) -> dict:
    h = store.get(conn, "habits", id)
    if h is None or h["deleted"]:
        raise not_found("habit not found")
    return h


@router.get("/habits")
def list_habits(date: DateQuery, include_archived: bool = False,
                conn: sqlite3.Connection = DB) -> list[dict]:
    # Archived habits stay hidden, except on a day they were checked in (so past days read correctly).
    where = "" if include_archived else (
        "archived = 0 OR id IN (SELECT habit_id FROM checkins WHERE date = ? AND deleted = 0)")
    rows = store.list_rows(conn, "habits", where, () if include_archived else (date,), order="sort, name")
    return [_view(conn, h, date) for h in rows]


@router.post("/habits")
def create_habit(body: HabitIn, conn: sqlite3.Connection = DB) -> dict:
    h = store.upsert(conn, "habits", str(uuid.uuid4()), {**body.model_dump(), "archived": 0})
    return _view(conn, h, body.start_date)


@router.patch("/habits/{id}")
def patch_habit(id: str, body: HabitPatch, conn: sqlite3.Connection = DB) -> dict:
    h = _habit(conn, id)
    merged = {k: h[k] for k in _EDITABLE} | body.model_dump(exclude_unset=True)
    merged["archived"] = int(bool(merged["archived"]))
    try:
        # A stored color from a newer version is kept as-is (the UI shows the default); only a color sent now is checked.
        check = {k: v for k, v in merged.items() if k != "archived"}
        if check.get("color") not in SWATCHES:
            check["color"] = None
        HabitIn(**check)
    except ValueError as e:
        raise HTTPException(422, str(e)) from None
    h = store.upsert(conn, "habits", id, merged)
    return _view(conn, h, h["start_date"])


@router.delete("/habits/{id}", status_code=204)
def delete_habit(id: str, conn: sqlite3.Connection = DB) -> Response:
    _habit(conn, id)
    store.soft_delete(conn, "habits", id)
    return Response(status_code=204)


@router.put("/checkins/{habit_id}/{date}")
def checkin(habit_id: str, date: DatePath, body: CheckinIn, conn: sqlite3.Connection = DB) -> dict:
    h = _habit(conn, habit_id)
    store.upsert(conn, "checkins", f"{habit_id}_{date}", {"habit_id": habit_id, "date": date, "value": body.value})
    if date < h["start_date"]:  # back-filled an earlier day: the habit counts from there
        h = store.upsert(conn, "habits", habit_id, {k: h[k] for k in _EDITABLE} | {"start_date": date})
    return _view(conn, h, date)


@router.get("/checkins")
def list_checkins(start: DateQuery, end: DateQuery, conn: sqlite3.Connection = DB) -> list[dict]:
    rows = store.list_rows(
        conn, "checkins",
        "date BETWEEN ? AND ? AND habit_id IN (SELECT id FROM habits WHERE deleted = 0)",
        (start, end), order="date, habit_id")
    return [{"habit_id": r["habit_id"], "date": r["date"], "value": r["value"]} for r in rows]


@router.get("/habits/{id}/grid")
def grid(id: str, start: DateQuery, end: DateQuery, conn: sqlite3.Connection = DB) -> list[dict]:
    h = _habit(conn, id)
    return completion_grid(_spec(h), _values(conn, id), start, end)
