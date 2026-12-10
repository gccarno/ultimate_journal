"""Regression tests for findings from the final branch review."""

import sqlite3
from contextlib import contextmanager

from fastapi.testclient import TestClient

from app.core.db import Database

D = "2026-12-09"


# Finding 2: a failed commit must not return 200 ("Saved") to the client.
class FailingCommitDB(Database):
    @contextmanager
    def connect(self):
        with super().connect() as conn:
            yield conn
            raise sqlite3.OperationalError("database is locked")


def test_failed_commit_returns_500(app):
    with TestClient(app, raise_server_exceptions=False) as c:
        app.state.db = FailingCommitDB(app.state.db.path)
        r = c.put(f"/api/entries/{D}/morning", json={"prompt_id": "p", "prompt_text": "q", "fields": {"answer": "x"}})
        assert r.status_code == 500


# Finding 3: free-text names and prompts must not become Markdown headings.
def test_export_habit_names_and_prompts_cannot_make_headings(client):
    h = client.post("/api/habits", json={"name": "# Pushups", "kind": "boolean", "frequency": "daily",
                                         "start_date": D}).json()
    client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 1})
    client.put(f"/api/entries/{D}/evening", json={"prompt_id": "p", "prompt_text": "What?\n# X", "fields": {"answer": "a"}})
    client.post("/api/thought-records", json={"date": D, "automatic_thought": "t",
                                              "emotions": [{"name": "# sad", "before": 50, "after": None}]})
    text = client.get(f"/api/export/markdown?start={D}&end={D}").text
    headings = [line for line in text.splitlines() if line.startswith("#")]
    assert headings == [f"# Journal export: {D} to {D}", f"## {D} (Wednesday)", "### Evening",
                        "### Habits", "### Thought record"]
    assert "- \\# Pushups ✓" in text
    assert "**Prompt:** What? # X" in text


# Finding 4: restore must reject rows the API itself would reject.
def _backup(**tables):
    return {"version": 1, **tables}


def test_import_rejects_invalid_habit(client):
    bad = {"id": "h", "created_at": D, "name": "Read", "kind": "numeric", "target": None,
           "frequency": "daily", "start_date": "yesterday", "archived": 0, "sort": 0}
    assert client.post("/api/import/json", json=_backup(habits=[bad])).status_code == 422
    assert client.get(f"/api/habits?date={D}").status_code == 200


def test_import_rejects_entry_id_mismatch_and_bad_fields(client):
    base = {"created_at": D, "date": D, "slot": "morning", "mood": 5, "prompt_id": "p", "prompt_text": "q"}
    assert client.post("/api/import/json", json=_backup(
        entries=[{**base, "id": "2026-01-01_morning", "fields": {}}])).status_code == 422
    assert client.post("/api/import/json", json=_backup(
        entries=[{**base, "id": f"{D}_morning", "fields": "oops"}])).status_code == 422


def test_import_rejects_bad_checkin_and_thought(client):
    assert client.post("/api/import/json", json=_backup(checkins=[
        {"id": "h_2026-12-09", "created_at": D, "habit_id": "h", "date": "12/09", "value": 1}])).status_code == 422
    assert client.post("/api/import/json", json=_backup(thought_records=[
        {"id": "t", "created_at": D, "date": D, "automatic_thought": "x", "distortions": ["made_up"]}])).status_code == 422


# Finding 7: a past day still shows check-ins of habits archived since.
def test_archived_habit_with_checkin_listed_for_that_day(client):
    h = client.post("/api/habits", json={"name": "Old", "kind": "boolean", "frequency": "daily",
                                         "start_date": "2026-12-01"}).json()
    client.put(f"/api/checkins/{h['id']}/2026-12-05", json={"value": 1})
    client.patch(f"/api/habits/{h['id']}", json={"archived": True})
    day = client.get("/api/habits?date=2026-12-05").json()
    assert [v["name"] for v in day] == ["Old"] and day[0]["archived"] is True
    assert client.get(f"/api/habits?date={D}").json() == []
