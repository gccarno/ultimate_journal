"""Habit progress: streaks, weekly goals, completion grid. Pure, ported to Kotlin in Phase 3.

Daily: count consecutive met days backwards; an unmet *today* is skipped (the day isn't over).
Weekly: ISO weeks (Mon-Sun); a week counts if >= per_week days were met; an incomplete
*current* week is skipped. Counting stops at the first miss or at the habit's start.

Bad habits (polarity "bad"): a tick (value >= 1) is a slip; a numeric target is a limit and a day is clean
when its value (missing = 0) is at or under it. Daily: a slip today makes the streak 0, otherwise count clean
days back from yesterday. Weekly: per_week is the most slip days allowed; the current week counts only once
it's over, unless it already has too many slips (streak 0).

A numeric habit with no target is tracking only: no goal, never met, no streak."""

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
    polarity: Literal["good", "bad"] = "good"


SWATCHES: tuple[str, ...] = ("green", "red", "amber", "blue", "teal", "purple", "pink", "slate")


def has_goal(spec: HabitSpec) -> bool:
    return spec.kind == "boolean" or spec.target is not None


def is_met(spec: HabitSpec, value: float | None) -> bool:
    """Whether the day counts toward the goal (for a bad habit: a clean day)."""
    if not has_goal(spec):
        return False
    if spec.polarity == "bad":
        if spec.kind == "boolean":
            return value is None or value < 1
        return (value or 0) <= spec.target  # type: ignore[operator]
    if value is None:
        return False
    if spec.kind == "boolean":
        return value >= 1
    return value >= spec.target  # type: ignore[operator]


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


def _slips_in_week(spec: HabitSpec, values: dict[str, float], monday: date, upto: date) -> int:
    start = _d(spec.start_date)
    n = 0
    for i in range(7):
        d = monday + timedelta(days=i)
        if d > upto:
            break
        if d >= start and not is_met(spec, values.get(d.isoformat())):
            n += 1
    return n


def _bad_streak(spec: HabitSpec, values: dict[str, float], t: date, start: date) -> int:
    streak = 0
    if spec.frequency == "daily":
        if not is_met(spec, values.get(t.isoformat())):
            return 0
        d = t - timedelta(days=1)
        while d >= start and is_met(spec, values.get(d.isoformat())):
            streak += 1
            d -= timedelta(days=1)
        return streak
    allowed = spec.per_week or 0
    week = _monday(t)
    if _slips_in_week(spec, values, week, t) > allowed:
        return 0
    week -= timedelta(days=7)
    while week + timedelta(days=6) >= start and _slips_in_week(spec, values, week, week + timedelta(days=6)) <= allowed:
        streak += 1
        week -= timedelta(days=7)
    return streak


def current_streak(spec: HabitSpec, values: dict[str, float], today: str) -> int | None:
    """None for a tracking-only habit."""
    if not has_goal(spec):
        return None
    t, start = _d(today), _d(spec.start_date)
    if spec.polarity == "bad":
        return _bad_streak(spec, values, t, start)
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
    """Good: (days met this week, goal). Bad: (slip days this week, slips allowed). Tracking only: (0, 0)."""
    t = _d(today)
    if not has_goal(spec):
        return 0, 0
    if spec.polarity == "bad":
        allowed = (spec.per_week or 0) if spec.frequency == "weekly" else 0
        return _slips_in_week(spec, values, _monday(t), t), allowed
    goal = spec.per_week if spec.frequency == "weekly" and spec.per_week else 7
    return _met_in_week(spec, values, _monday(t), t), goal


def recent_total(values: dict[str, float], today: str, days: int = 7) -> float:
    """Sum of the values for the `days` dates ending at `today`."""
    t = _d(today)
    return sum(values.get((t - timedelta(days=i)).isoformat(), 0.0) for i in range(days))


def completion_grid(spec: HabitSpec, values: dict[str, float], start: str, end: str) -> list[dict]:
    out, d, e, s = [], _d(start), _d(end), _d(spec.start_date)
    while d <= e:
        v = values.get(d.isoformat())
        out.append({"date": d.isoformat(), "value": v, "met": is_met(spec, v), "before_start": d < s})
        d += timedelta(days=1)
    return out
