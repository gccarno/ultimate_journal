"""Insights over a date range: mood trend, habit completion, thinking traps, emotion shift."""

from __future__ import annotations

from collections import Counter
from datetime import date, timedelta

from app.core.habits import HabitSpec, is_met


def mood_series(entries: list[dict]) -> list[dict]:
    days: dict[str, dict] = {}
    for e in entries:
        if e.get("mood") is None:
            continue
        days.setdefault(e["date"], {"date": e["date"], "morning": None, "evening": None})[e["slot"]] = e["mood"]
    return [days[d] for d in sorted(days)]


def habit_rate(spec: HabitSpec, values: dict[str, float], start: str, end: str) -> tuple[int, int]:
    """(met, possible). Daily: days from max(start, habit start). Weekly: per_week per Mon-Sun week
    touched by that span, with each week's met count capped at per_week."""
    s, e = max(date.fromisoformat(start), date.fromisoformat(spec.start_date)), date.fromisoformat(end)
    if s > e:
        return 0, 0
    met_days = [s + timedelta(days=i) for i in range((e - s).days + 1)
                if is_met(spec, values.get((s + timedelta(days=i)).isoformat()))]
    if spec.frequency == "daily":
        return len(met_days), (e - s).days + 1
    goal = spec.per_week or 7
    weeks: Counter = Counter(d - timedelta(days=d.weekday()) for d in met_days)
    first, last = s - timedelta(days=s.weekday()), e - timedelta(days=e.weekday())
    n_weeks = (last - first).days // 7 + 1
    return sum(min(c, goal) for c in weeks.values()), goal * n_weeks


def top_distortions(thoughts: list[dict], names: dict[str, str]) -> list[dict]:
    counts = Counter(d for t in thoughts for d in t.get("distortions") or [])
    order = list(names)
    ranked = sorted(counts, key=lambda d: (-counts[d], order.index(d) if d in order else len(order)))
    return [{"id": d, "name": names.get(d, d), "count": counts[d]} for d in ranked]


def emotion_shift(thoughts: list[dict]) -> dict:
    pairs, records = [], 0
    for t in thoughts:
        complete = [(em["before"], em["after"]) for em in t.get("emotions") or [] if em.get("after") is not None]
        if complete:
            records += 1
            pairs += complete
    if not pairs:
        return {"records": 0, "avg_before": None, "avg_after": None}
    return {"records": records, "avg_before": sum(b for b, _ in pairs) / len(pairs),
            "avg_after": sum(a for _, a in pairs) / len(pairs)}
