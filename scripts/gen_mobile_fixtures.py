"""Generate the JSON fixtures the Android (Kotlin) ports are checked against.

Run: cd backend && uv run python ../scripts/gen_mobile_fixtures.py
Deterministic (seeded); backend/tests/test_mobile_fixtures.py fails if fixtures/ is stale."""

from __future__ import annotations

import json
import random
import sys
from datetime import date, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "backend"))

from app.cloud import mapping  # noqa: E402
from app.cloud.sync import ORDER  # noqa: E402
from app.core.content import Prompt  # noqa: E402
from app.core.habits import HabitSpec, completion_grid, current_streak, is_met, recent_total, week_progress  # noqa: E402
from app.core.quotes import OwnQuote, pick_quote  # noqa: E402
from app.core.rotation import pick_prompt  # noqa: E402

SEED = 20261212


def _rotation(rng: random.Random) -> list[dict]:
    builtin = json.loads((ROOT / "content" / "prompts.json").read_text("utf-8"))
    cases: list[dict] = []
    for slot in ("morning", "evening"):
        prompts = [Prompt(**p) for p in builtin if p["slot"] == slot]
        prompts += [Prompt(id=f"custom-{slot}-{i}", text="custom", slot=slot, technique="custom", builtin=False)
                    for i in (1, 2)]
        for n in range(32):
            d = (date(2026, 1, 1) + timedelta(days=rng.randrange(365))).isoformat()
            cands = rng.sample(prompts, rng.randint(1, len(prompts)))
            used = rng.sample(prompts, rng.randint(0, len(prompts))) if n % 4 else []
            last_used = {p.id: (date(2026, 1, 1) + timedelta(days=rng.randrange(365))).isoformat() for p in used}
            picked = pick_prompt(cands, last_used, d)
            cases.append({"date": d, "candidates": [p.id for p in cands], "lastUsed": last_used,
                          "expected": picked.id if picked else None})
    cases.append({"date": "2026-06-15", "candidates": [], "lastUsed": {}, "expected": None})
    return cases


def _habit_case(spec: HabitSpec, values: dict[str, float], today: str, met_value: float | None) -> dict:
    done, goal = week_progress(spec, values, today)
    return {
        "spec": {"kind": spec.kind, "target": spec.target, "frequency": spec.frequency, "perWeek": spec.per_week,
                 "startDate": spec.start_date, "polarity": spec.polarity},
        "values": values, "today": today,
        "streak": current_streak(spec, values, today),
        "week": [done, goal], "metValue": met_value, "met": is_met(spec, met_value),
        "total7": recent_total(values, today),
        # The last week of the Habits page grid, as [date, met, before_start].
        "grid": [[c["date"], c["met"], c["before_start"]] for c in completion_grid(
            spec, values, (date.fromisoformat(today) - timedelta(days=6)).isoformat(), today)],
    }


def _habits(rng: random.Random) -> list[dict]:
    cases: list[dict] = []
    for polarity in ("good", "bad"):
        for kind in ("boolean", "numeric"):
            for freq in ("daily", "weekly"):
                for _ in range(55):
                    today = date(2026, 1, 1) + timedelta(days=rng.randrange(365))
                    start = today - timedelta(days=rng.randint(0, 60))
                    target = (None if rng.random() < 0.2 else float(rng.randint(1, 10))) if kind == "numeric" else None
                    per_week = (rng.randint(1, 7) if polarity == "good" else rng.randint(0, 6)) if freq == "weekly" else None
                    spec = HabitSpec(kind, target, freq, per_week, start.isoformat(), polarity)
                    density = rng.choice([0.05, 0.2, 0.5, 0.8, 0.95])
                    values: dict[str, float] = {}
                    for back in range(0, 75):
                        d = today - timedelta(days=back)
                        if rng.random() < density:
                            values[d.isoformat()] = float(rng.randint(0, 1)) if kind == "boolean" else float(rng.randint(0, 12))
                    met_value = None if rng.random() < 0.2 else (
                        float(rng.randint(0, 1)) if kind == "boolean" else float(rng.randint(0, 12)))
                    cases.append(_habit_case(spec, values, today.isoformat(), met_value))
    # Edge cases: slip today, value exactly at the limit, no values at all, a slip before the start date,
    # tracking-only with fractional values.
    t = "2026-12-16"  # a Wednesday
    bad_bool = HabitSpec("boolean", None, "daily", None, "2026-12-01", "bad")
    cases.append(_habit_case(bad_bool, {t: 1.0, "2026-12-10": 1.0}, t, 1.0))
    cases.append(_habit_case(HabitSpec("numeric", 60.0, "daily", None, "2026-12-01", "bad"),
                             {"2026-12-15": 60.0, "2026-12-14": 60.5}, t, 60.0))
    cases.append(_habit_case(bad_bool, {}, t, None))
    cases.append(_habit_case(HabitSpec("boolean", None, "weekly", 0, "2026-12-07", "bad"), {"2026-12-05": 1.0}, t, 0.0))
    cases.append(_habit_case(HabitSpec("numeric", None, "daily", None, "2026-12-01"), {"2026-12-10": 2.5, t: 1.25}, t, 3.0))
    return cases


def _quotes(rng: random.Random) -> list[dict]:
    cases: list[dict] = []
    first = date(2026, 12, 1)
    for n in range(60):
        builtin = [f"b{i}" for i in range(rng.randint(1, 30))] if n else []
        own = [OwnQuote(id=f"o{i}", start_date=(first + timedelta(days=rng.randrange(20))).isoformat(),
                        created_at=f"2026-12-{rng.randint(1, 20):02d}T0{rng.randrange(3)}:00:00.000Z")
               for i in range(rng.randrange(6) if n else 0)]
        d = (first + timedelta(days=rng.randrange(30))).isoformat()
        cases.append({"date": d, "builtin": builtin, "own": [q.model_dump() for q in own],
                      "expected": pick_quote(builtin, own, d)})
    return cases


def _mapping() -> dict:
    return {
        "order": list(ORDER),
        "collections": dict(mapping.COLLECTIONS),
        "columns": {t: {c: ("__required__" if d is mapping.REQUIRED else d) for c, d in cols.items()}
                    for t, cols in mapping.COLUMNS.items()},
        "bools": sorted(mapping._BOOLS),
        "floats": sorted(mapping._FLOATS),
        "arrays": sorted(mapping._ARRAYS),
    }


def build() -> dict[str, object]:
    rng = random.Random(SEED)
    return {"rotation.json": _rotation(rng), "habits.json": _habits(rng), "mapping.json": _mapping(),
            "quotes.json": _quotes(rng)}


def main() -> None:
    out = ROOT / "fixtures"
    out.mkdir(exist_ok=True)
    for name, value in build().items():
        with open(out / name, "w", encoding="utf-8", newline="\n") as f:
            f.write(json.dumps(value, indent=1, sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
