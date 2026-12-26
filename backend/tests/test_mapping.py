import sqlite3

import pytest

from app.cloud.mapping import COLUMNS, COLLECTIONS, from_doc, to_doc
from app.core.db import Database

SYS = {"created_at": "2026-12-09T07:00:00.000Z", "updated_at": "2026-12-09T07:05:00.000Z",
       "deleted": 0, "dirty": 1, "device": "web"}

ROWS = {
    "entries": {"id": "2026-12-09_morning", "date": "2026-12-09", "slot": "morning", "mood": 7,
                "prompt_id": "p1", "prompt_text": "What matters today?", "fields": '{"intention": "walk"}'},
    "habits": {"id": "h1", "name": "Walk", "kind": "numeric", "unit": "min", "target": 30.0,
               "frequency": "weekly", "per_week": 3, "start_date": "2026-12-01", "archived": 0, "sort": 2,
               "polarity": "bad", "color": "teal"},
    "checkins": {"id": "h1_2026-12-09", "habit_id": "h1", "date": "2026-12-09", "value": 1.0},
    "thought_records": {"id": "t1", "entry_id": None, "date": "2026-12-09", "situation": "meeting",
                        "automatic_thought": "I'll fail", "emotions": '[{"name": "anxious", "before": 80, "after": 40}]',
                        "distortions": '["catastrophizing"]', "evidence_for": "a", "evidence_against": "b",
                        "balanced_thought": "c"},
    "prompts": {"id": "c1", "text": "Name one win", "slot": "evening", "technique": "gratitude", "active": 1},
    "worksheets": {"id": "w1", "entry_id": None, "date": "2026-12-09", "template_id": "weigh_it_up",
                   "answers": '{"subject": "x", "balance": 35}'},
}


@pytest.mark.parametrize("table", list(ROWS))
def test_round_trip(table):
    row = {**SYS, **ROWS[table]}
    expected = {k: v for k, v in row.items() if k != "dirty"}
    assert from_doc(table, to_doc(table, row)) == expected


def test_camel_case_and_types():
    doc = to_doc("thought_records", {**SYS, **ROWS["thought_records"]})
    assert doc["distortions"] == ["catastrophizing"]
    assert doc["automaticThought"] == "I'll fail"
    assert isinstance(doc["emotions"], str)
    assert doc["deleted"] is False
    assert "dirty" not in doc and "syncedAt" not in doc
    habit = to_doc("habits", {**SYS, **ROWS["habits"]})
    assert habit["archived"] is False and habit["perWeek"] == 3 and habit["startDate"] == "2026-12-01"
    assert to_doc("entries", {**SYS, **ROWS["entries"]})["promptText"] == "What matters today?"


def test_numbers_are_floats():
    v = to_doc("checkins", {**SYS, **ROWS["checkins"], "value": 1})["value"]
    assert v == 1.0 and isinstance(v, float)
    t = to_doc("habits", {**SYS, **ROWS["habits"], "target": 30})["target"]
    assert isinstance(t, float)
    assert to_doc("habits", {**SYS, **ROWS["habits"], "target": None})["target"] is None


def test_from_doc_ignores_unknown_and_fills_defaults():
    doc = to_doc("entries", {**SYS, **ROWS["entries"]})
    doc["syncedAt"] = "2026-12-09T07:05:01Z"
    del doc["mood"], doc["fields"]
    row = from_doc("entries", doc)
    assert "syncedAt" not in row
    assert row["mood"] is None and row["fields"] == "{}"


def test_from_doc_missing_required_raises():
    doc = to_doc("habits", {**SYS, **ROWS["habits"]})
    del doc["name"]
    with pytest.raises(ValueError):
        from_doc("habits", doc)


def test_unknown_table():
    with pytest.raises(ValueError):
        to_doc("nope", {})
    with pytest.raises(ValueError):
        from_doc("nope", {})


def test_columns_match_schema(tmp_path):
    db = Database(tmp_path / "j.db")
    db.init()
    with db.connect() as conn:
        for table in COLLECTIONS:
            cols = {r[1] for r in conn.execute(f"PRAGMA table_info({table})")}
            assert set(COLUMNS[table]) == cols - {"dirty"}, table


def test_doc_without_polarity_is_good():
    doc = to_doc("habits", {**SYS, **ROWS["habits"], "polarity": "bad", "color": "blue"})
    assert doc["polarity"] == "bad" and doc["color"] == "blue"
    assert from_doc("habits", doc)["polarity"] == "bad"
    del doc["polarity"], doc["color"]
    row = from_doc("habits", doc)
    assert row["polarity"] == "good" and row["color"] is None


def test_unknown_polarity_reads_as_good():
    # A future or buggy client must not wedge sync on the SQLite CHECK: unknown values read as good.
    doc = to_doc("habits", {**SYS, **ROWS["habits"], "polarity": "bad"})
    doc["polarity"] = "neutral"
    assert from_doc("habits", doc)["polarity"] == "good"
