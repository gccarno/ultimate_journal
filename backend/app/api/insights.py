from __future__ import annotations

import sqlite3
from datetime import date

from fastapi import APIRouter, Request

from app.api.common import DateQuery
from app.api.deps import DB
from app.api.habits import _spec, _values
from app.core import store
from app.core.habits import has_goal, recent_total
from app.core.insights import emotion_shift, habit_rate, mood_series, top_distortions

router = APIRouter(prefix="/api", tags=["insights"])


@router.get("/insights")
def insights(start: DateQuery, end: DateQuery, request: Request, conn: sqlite3.Connection = DB) -> dict:
    rng = ("date BETWEEN ? AND ?", (start, end))
    habits, totals = [], []
    for h in store.list_rows(conn, "habits", "archived = 0", order="sort, name"):
        spec, values = _spec(h), _values(conn, h["id"])
        if not has_goal(spec):  # tracking only: a total for the range instead of a rate
            days = (date.fromisoformat(end) - date.fromisoformat(start)).days + 1
            totals.append({"habit_id": h["id"], "name": h["name"], "unit": h["unit"], "color": h["color"],
                           "polarity": h["polarity"], "total": recent_total(values, end, days)})
            continue
        met, possible = habit_rate(spec, values, start, end)
        if possible:
            habits.append({"habit_id": h["id"], "name": h["name"], "met": met, "possible": possible,
                           "rate": met / possible, "polarity": h["polarity"], "color": h["color"]})
    thoughts = store.list_rows(conn, "thought_records", *rng)
    return {
        "mood": mood_series(store.list_rows(conn, "entries", *rng)),
        "habits": habits,
        "habit_totals": totals,
        "distortions": top_distortions(thoughts, {d.id: d.name for d in request.app.state.content.distortions}),
        "emotion_shift": emotion_shift(thoughts),
    }
