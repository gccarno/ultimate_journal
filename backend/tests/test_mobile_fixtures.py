import importlib.util
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("gen_mobile_fixtures", ROOT / "scripts" / "gen_mobile_fixtures.py")
gen_mobile_fixtures = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gen_mobile_fixtures)


def test_fixtures_are_fresh():
    built = gen_mobile_fixtures.build()
    for name, value in built.items():
        on_disk = (ROOT / "fixtures" / name).read_text(encoding="utf-8")
        assert on_disk == json.dumps(value, indent=1, sort_keys=True) + "\n", f"{name} is stale: run scripts/gen_mobile_fixtures.py"


def test_fixture_coverage():
    b = gen_mobile_fixtures.build()
    assert len(b["rotation.json"]) >= 60 and any(c["expected"] is None for c in b["rotation.json"])
    kinds = {(c["spec"]["kind"], c["spec"]["frequency"]) for c in b["habits.json"]}
    assert kinds == {("boolean", "daily"), ("boolean", "weekly"), ("numeric", "daily"), ("numeric", "weekly")}
    assert len(b["habits.json"]) >= 200
    assert b["mapping.json"]["order"] == ["habits", "prompts", "entries", "checkins", "thought_records", "worksheets", "quotes"]
    assert any(c["expected"] and c["expected"].startswith("o") for c in b["quotes.json"])
