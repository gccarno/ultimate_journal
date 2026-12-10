from __future__ import annotations

import sqlite3

from fastapi import APIRouter, Depends, Request

from app.api.common import DateQuery
from app.api.deps import get_conn
from app.api.habits import _spec, _values
from app.core import store
from app.core.insights import emotion_shift, habit_rate, mood_series, top_distortions

router = APIRouter(prefix="/api", tags=["insights"])


@router.get("/insights")
def insights(start: DateQuery, end: DateQuery, request: Request, conn: sqlite3.Connection = Depends(get_conn)) -> dict:
    rng = ("date BETWEEN ? AND ?", (start, end))
    habits = []
    for h in store.list_rows(conn, "habits", "archived = 0", order="sort, name"):
        met, possible = habit_rate(_spec(h), _values(conn, h["id"]), start, end)
        if possible:
            habits.append({"habit_id": h["id"], "name": h["name"], "met": met, "possible": possible,
                           "rate": met / possible})
    thoughts = store.list_rows(conn, "thought_records", *rng)
    return {
        "mood": mood_series(store.list_rows(conn, "entries", *rng)),
        "habits": habits,
        "distortions": top_distortions(thoughts, {d.id: d.name for d in request.app.state.content.distortions}),
        "emotion_shift": emotion_shift(thoughts),
    }
