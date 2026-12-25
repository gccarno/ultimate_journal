"""The weekly habit report: each habit's figures for eight Monday-Sunday weeks, and how the last one compares. Pure."""

from __future__ import annotations

from datetime import date, timedelta

from app.core.habits import HabitSpec, has_goal, week_progress
from app.core.insights import habit_rate

WEEKS = 8
AVERAGED = 4  # earlier weeks the reviewed one is compared with
NEEDED = 2    # fewer full earlier weeks than this is too early to tell

TREND_TEXT = {"better": "getting better", "worse": "slipping", "steady": "steady", "up": "up", "down": "down",
              "early": "too early to tell", None: "the week isn't over"}


def _shift(day: str, n: int) -> str:
    return (date.fromisoformat(day) + timedelta(days=n)).isoformat()


def is_monday(day: str) -> bool:
    return date.fromisoformat(day).weekday() == 0


def week_end(week: str) -> str:
    return _shift(week, 6)


def is_finished(week: str, today: str) -> bool:
    """A week counts as finished from its Sunday."""
    return today >= week_end(week)


def _measure(spec: HabitSpec) -> str:
    if not has_goal(spec):
        return "total"
    # habit_rate gives one weekly pass or fail here, too coarse for a trend.
    return "slips" if spec.polarity == "bad" and spec.frequency == "weekly" else "goal"


def _figures(spec: HabitSpec, values: dict[str, float], measure: str, week: str, today: str) -> dict | None:
    end = min(week_end(week), today)
    if spec.start_date > end:
        return None
    if measure == "goal":
        value, of = habit_rate(spec, values, week, end)
    elif measure == "slips":
        value, of = week_progress(spec, values, end)
    else:
        value, of = sum(v for d, v in values.items() if week <= d <= end), None
    return {"week": week, "value": value, "of": of}


def _trend(measure: str, weeks: list[dict | None], full: list[bool]) -> str:
    now = weeks[-1]
    earlier = [w for w, f in zip(weeks[:-1], full[:-1]) if w and f][-AVERAGED:]
    if now is None or len(earlier) < NEEDED:
        return "early"
    if measure == "goal":
        average = sum(w["value"] / w["of"] for w in earlier) / len(earlier)
        change, step, words = now["value"] / now["of"] - average, 0.10, ("better", "worse")
    elif measure == "slips":
        average = sum(w["value"] for w in earlier) / len(earlier)
        change, step, words = average - now["value"], 1, ("better", "worse")
    else:
        average = sum(w["value"] for w in earlier) / len(earlier)
        change, step, words = now["value"] - average, average * 0.10, ("up", "down")
    change = round(change, 9)
    if change == 0 or abs(change) < round(step, 9):
        return "steady"
    return words[0] if change > 0 else words[1]


def habit_report(spec: HabitSpec, values: dict[str, float], week: str, today: str) -> dict:
    """`weeks` runs oldest first and ends with `week`; None is a week before the habit began.
    `trend` is None while `week` is unfinished."""
    measure = _measure(spec)
    mondays = [_shift(week, -7 * n) for n in reversed(range(WEEKS))]
    weeks = [_figures(spec, values, measure, m, today) for m in mondays]
    full = [spec.start_date <= m for m in mondays]  # a part first week would drag the average
    trend = _trend(measure, weeks, full) if is_finished(week, today) else None
    return {"measure": measure, "weeks": weeks, "trend": trend}


def _num(v: float) -> str:
    return f"{round(v, 2):g}" if abs(v) < 1e6 else str(round(v))


def report_text(rows: list[dict]) -> str:
    """The report as Claude reads it. A row is `habit_report` plus name, polarity and unit,
    for a habit that had begun by the reviewed week."""
    lines = []
    for r in rows:
        weeks = [w for w in r["weeks"] if w]
        if r["measure"] == "goal":
            what, cells = "goals met each week", [f"{w['value']}/{w['of']}" for w in weeks]
        elif r["measure"] == "slips":
            allowed = weeks[-1]["of"]
            what, cells = f"slip days each week, at most {allowed} allowed", [_num(w["value"]) for w in weeks]
        else:
            unit = " ".join(str(r["unit"] or "").split())
            what, cells = "total each week" + (f" in {unit}" if unit else ""), [_num(w["value"]) for w in weeks]
        kind = "tracked only" if r["measure"] == "total" else f"{r['polarity']} habit"
        lines.append(f"- {' '.join(r['name'].split())} ({kind}), {what}: {', '.join(cells)}. "
                     f"Trend: {TREND_TEXT[r['trend']]}")
    return "\n".join(lines)
