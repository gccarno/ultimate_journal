"""Habit progress: streaks, weekly goals, completion grid. Pure, ported to Kotlin in Phase 3.

Daily: count consecutive met days backwards; an unmet *today* is skipped (the day isn't over).
Weekly: ISO weeks (Mon-Sun); a week counts if >= per_week days were met; an incomplete
*current* week is skipped. Counting stops at the first miss or at the habit's start."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date, timedelta
from typing import Literal


@dataclass(frozen=True)
class HabitSpec:
    kind: Literal["boolean", "numeric"]
    target: float | None
    frequency: Literal["daily", "weekly"]
    per_week: int | None
    start_date: str


def is_met(spec: HabitSpec, value: float | None) -> bool:
    if value is None:
        return False
    if spec.kind == "boolean":
        return value >= 1
    return spec.target is not None and value >= spec.target


def _d(s: str) -> date:
    return date.fromisoformat(s)


def _monday(d: date) -> date:
    return d - timedelta(days=d.weekday())


def _met_in_week(spec: HabitSpec, values: dict[str, float], monday: date, upto: date) -> int:
    n = 0
    for i in range(7):
        d = monday + timedelta(days=i)
        if d > upto:
            break
        if is_met(spec, values.get(d.isoformat())):
            n += 1
    return n


def current_streak(spec: HabitSpec, values: dict[str, float], today: str) -> int:
    t, start = _d(today), _d(spec.start_date)
    streak = 0
    if spec.frequency == "daily":
        d = t if is_met(spec, values.get(today)) else t - timedelta(days=1)
        while d >= start and is_met(spec, values.get(d.isoformat())):
            streak += 1
            d -= timedelta(days=1)
        return streak
    goal = spec.per_week or 7
    week = _monday(t)
    if _met_in_week(spec, values, week, t) < goal:
        week -= timedelta(days=7)
    while week + timedelta(days=6) >= start and _met_in_week(spec, values, week, week + timedelta(days=6)) >= goal:
        streak += 1
        week -= timedelta(days=7)
    return streak


def week_progress(spec: HabitSpec, values: dict[str, float], today: str) -> tuple[int, int]:
    t = _d(today)
    goal = spec.per_week if spec.frequency == "weekly" and spec.per_week else 7
    return _met_in_week(spec, values, _monday(t), t), goal


def completion_grid(spec: HabitSpec, values: dict[str, float], start: str, end: str) -> list[dict]:
    out, d, e, s = [], _d(start), _d(end), _d(spec.start_date)
    while d <= e:
        v = values.get(d.isoformat())
        out.append({"date": d.isoformat(), "value": v, "met": is_met(spec, v), "before_start": d < s})
        d += timedelta(days=1)
    return out
