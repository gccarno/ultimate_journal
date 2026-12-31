import pytest
from fastapi.testclient import TestClient

from app.core import clock
from app.core.export import render_markdown
from app.main import create_app

D = "2026-12-09"
NOW = "2026-12-09T22:00:00.000Z"


@pytest.fixture
def fixed(monkeypatch):
    monkeypatch.setattr(clock, "now_iso", lambda: NOW)


def seed(client):
    client.put(f"/api/entries/{D}/morning", json={
        "mood": 6, "prompt_id": "p1", "prompt_text": "What worries you?",
        "fields": {"intention": "Stay focused", "answer": "The review"}})
    client.put(f"/api/entries/{D}/evening", json={
        "mood": 7, "prompt_id": "p2", "prompt_text": "What went well?",
        "fields": {"went_well": "Walked at lunch", "answer": "Review went fine"}})
    med = client.post("/api/habits", json={"name": "Meditate", "kind": "boolean", "frequency": "daily",
                                           "start_date": "2026-12-01"}).json()
    read = client.post("/api/habits", json={"name": "Read", "kind": "numeric", "target": 30, "unit": "pages",
                                            "frequency": "daily", "start_date": "2026-12-01", "sort": 1}).json()
    client.put(f"/api/checkins/{med['id']}/{D}", json={"value": 1})
    client.put(f"/api/checkins/{read['id']}/{D}", json={"value": 20})
    client.post("/api/thought-records", json={
        "date": D, "situation": "Boss pinged me", "automatic_thought": "I'm in trouble",
        "emotions": [{"name": "anxious", "before": 80, "after": 40}],
        "distortions": ["catastrophizing", "mind_reading"], "balanced_thought": "Probably routine"})
    return med, read


EXPECTED = """# Journal export: 2026-12-09 to 2026-12-09

_Generated 2026-12-09T22:00:00.000Z. 1 day with entries._

## 2026-12-09 (Wednesday)

### Morning: mood 6/10

**Intention**
> Stay focused

**Prompt:** What worries you?
> The review

### Evening: mood 7/10

**What went well**
> Walked at lunch

**Prompt:** What went well?
> Review went fine

### Habits

- Meditate ✓
- Read 20/30 pages ✗

### Thought record

**Situation**
> Boss pinged me

**Automatic thought**
> I'm in trouble

**Emotions:** anxious 80 → 40

**Thinking traps:** Catastrophizing, Mind reading

**Balanced thought**
> Probably routine
"""


def test_export_full_day(client, fixed):
    seed(client)
    r = client.get(f"/api/export/markdown?start={D}&end={D}")
    assert r.status_code == 200
    assert r.headers["content-type"].startswith("text/markdown")
    assert r.headers["content-disposition"] == f'attachment; filename="journal_{D}_{D}.md"'
    assert r.text == EXPECTED


def test_export_empty_range(client, fixed):
    r = client.get("/api/export/markdown?start=2026-01-01&end=2026-01-31")
    assert r.text == ("# Journal export: 2026-01-01 to 2026-01-31\n\n"
                      "_Generated 2026-12-09T22:00:00.000Z. 0 days with entries._\n\n"
                      "_No entries in this range._\n")


def test_export_quotes_user_text(client):
    client.put(f"/api/entries/{D}/morning", json={
        "prompt_id": "p", "prompt_text": "Q", "fields": {"answer": "# not a heading\nline2\n\nline4"}})
    text = client.get(f"/api/export/markdown?start={D}&end={D}").text
    assert "> # not a heading\n> line2\n>\n> line4\n" in text
    assert "\n# not a heading" not in text


def test_export_includes_archived_habit_and_pinned_prompt(client):
    p = client.post("/api/prompts", json={"text": "Custom Q?", "slot": "evening", "technique": "values"}).json()
    client.put(f"/api/entries/{D}/evening", json={"prompt_id": p["id"], "prompt_text": p["text"], "fields": {"answer": "a"}})
    client.delete(f"/api/prompts/{p['id']}")
    h = client.post("/api/habits", json={"name": "Old habit", "kind": "boolean", "frequency": "daily",
                                         "start_date": D}).json()
    client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 1})
    client.patch(f"/api/habits/{h['id']}", json={"archived": True})
    text = client.get(f"/api/export/markdown?start={D}&end={D}").text
    assert "**Prompt:** Custom Q?" in text and "Old habit ✓" in text


def _strip(dump):
    return {k: [{c: v for c, v in r.items() if c != "updated_at"} for r in rows] if isinstance(rows, list) else None
            for k, rows in dump.items() if k not in ("exported_at",)}


def test_json_round_trip(client, tmp_path):
    seed(client)
    dump = client.get("/api/export/json").json()
    assert dump["version"] == 1 and len(dump["entries"]) == 2 and len(dump["checkins"]) == 2
    assert "dirty" not in dump["entries"][0] and "deleted" not in dump["entries"][0]
    other = create_app(db_path=tmp_path / "other.db", static_dir=tmp_path / "none")
    with TestClient(other) as c2:
        r = c2.post("/api/import/json", json=dump)
        assert r.json() == {"imported": {"entries": 2, "habits": 2, "checkins": 2, "thought_records": 1, "prompts": 0,
                                         "worksheets": 0, "quotes": 0, "weekly_reviews": 0}}
        assert _strip(c2.get("/api/export/json").json()) == _strip(dump)


def test_import_bad_version_422(client):
    assert client.post("/api/import/json", json={"version": 2}).status_code == 422


def test_import_bad_rows_422_and_nothing_written(client):
    bad = {"version": 1, "entries": [{"id": "x", "created_at": NOW, "date": D, "slot": "morning", "fields": {}}],
           "habits": [{"id": "h", "created_at": NOW, "bogus_column": 1}]}
    assert client.post("/api/import/json", json=bad).status_code == 422
    assert client.get("/api/export/json").json()["entries"] == []


def _hb(name, kind, polarity="good", target=None, unit=None):
    return {"id": name, "name": name, "kind": kind, "polarity": polarity, "target": target, "unit": unit, "sort": 0}


def _md(habit, date, value):
    return render_markdown("2026-12-01", "2026-12-31", [], [habit],
                           [{"habit_id": habit["id"], "date": date, "value": value}], [], {}, "now", [], {})


def test_export_bad_boolean_slip():
    assert "- Snacking: slipped" in _md(_hb("Snacking", "boolean", "bad"), "2026-12-09", 1.0)


def test_export_bad_boolean_clean_day_lists_nothing():
    md = _md(_hb("Snacking", "boolean", "bad"), "2026-12-09", 0.0)
    assert "### Habits" not in md and "Snacking" not in md and "2026-12-09" not in md


def test_export_bad_numeric_limit():
    h = _hb("Screen time", "numeric", "bad", 60.0, "min")
    assert "- Screen time 45/60 min (limit) ✓" in _md(h, "2026-12-09", 45.0)
    assert "- Screen time 61/60 min (limit) ✗" in _md(h, "2026-12-09", 61.0)


def test_export_tracking_only():
    md = _md(_hb("Push-ups", "numeric", unit="reps"), "2026-12-09", 30.0)
    assert "- Push-ups 30 reps\n" in md or md.rstrip().endswith("- Push-ups 30 reps")
    assert "✓" not in md and "✗" not in md
