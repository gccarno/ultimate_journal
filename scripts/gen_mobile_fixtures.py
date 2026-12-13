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
from app.core.habits import HabitSpec, current_streak, is_met, week_progress  # noqa: E402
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


def _habits(rng: random.Random) -> list[dict]:
    cases: list[dict] = []
    for kind in ("boolean", "numeric"):
        for freq in ("daily", "weekly"):
            for _ in range(55):
                today = date(2026, 1, 1) + timedelta(days=rng.randrange(365))
                start = today - timedelta(days=rng.randint(0, 60))
                target = float(rng.randint(1, 10)) if kind == "numeric" else None
                per_week = rng.randint(1, 7) if freq == "weekly" else None
                spec = HabitSpec(kind, target, freq, per_week, start.isoformat())
                density = rng.choice([0.2, 0.5, 0.8, 0.95])
                values: dict[str, float] = {}
                for back in range(0, 75):
                    d = today - timedelta(days=back)
                    if rng.random() < density:
                        values[d.isoformat()] = float(rng.randint(0, 1)) if kind == "boolean" else float(rng.randint(0, 12))
                met_value = None if rng.random() < 0.2 else (
                    float(rng.randint(0, 1)) if kind == "boolean" else float(rng.randint(0, 12)))
                done, goal = week_progress(spec, values, today.isoformat())
                cases.append({
                    "spec": {"kind": kind, "target": target, "frequency": freq, "perWeek": per_week,
                             "startDate": spec.start_date},
                    "values": values, "today": today.isoformat(),
                    "streak": current_streak(spec, values, today.isoformat()),
                    "week": [done, goal], "metValue": met_value, "met": is_met(spec, met_value),
                })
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
    return {"rotation.json": _rotation(rng), "habits.json": _habits(rng), "mapping.json": _mapping()}


def main() -> None:
    out = ROOT / "fixtures"
    out.mkdir(exist_ok=True)
    for name, value in build().items():
        with open(out / name, "w", encoding="utf-8", newline="\n") as f:
            f.write(json.dumps(value, indent=1, sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
