import httpx
import pytest

from app.cloud.auth import TokenSource
from app.cloud.firestore import Firestore
from app.cloud.sync import forget_sync_state, get_meta, set_meta, sync_once
from app.core import clock, store
from app.core.db import Database
from tests.fake_firestore import PROJECT, FakeFirestore

T1, T2, T3, T4 = (f"2026-12-09T07:0{i}:00.000Z" for i in range(1, 5))


@pytest.fixture
def fake():
    return FakeFirestore()


@pytest.fixture
def fs(fake):
    http = httpx.Client(transport=fake.transport())
    return Firestore(http, PROJECT, TokenSource(http, "key", "rt-alice"))


@pytest.fixture
def db(tmp_path):
    d = Database(tmp_path / "j.db")
    d.init()
    return d


@pytest.fixture
def at(monkeypatch):
    """at(T) makes the next store writes stamp time T."""
    def set_time(t):
        monkeypatch.setattr(clock, "now_iso", lambda: t)
    return set_time


def entry(db, at, t, intention="walk", id="2026-12-09_morning"):
    at(t)
    with db.connect() as conn:
        return store.upsert(conn, "entries", id, {"date": "2026-12-09", "slot": "morning", "mood": 6,
                                                  "prompt_id": "p1", "prompt_text": "What matters?",
                                                  "fields": {"intention": intention}})


def habit(db, at, t, id="h1"):
    at(t)
    with db.connect() as conn:
        return store.upsert(conn, "habits", id, {"name": "Walk", "kind": "boolean", "frequency": "daily",
                                                 "start_date": "2026-12-01"})


def row(db, table, id):
    with db.connect() as conn:
        r = conn.execute(f"SELECT * FROM {table} WHERE id = ?", (id,)).fetchone()
    return dict(r) if r else None


def phone_entry(fake, t, intention="phone", deleted=False, id="2026-12-09_morning"):
    fake.phone_write(f"users/alice/entries/{id}", {
        "id": id, "createdAt": T1, "updatedAt": t, "deleted": deleted, "device": "android",
        "date": "2026-12-09", "slot": "morning", "mood": 4, "promptId": "p1", "promptText": "What matters?",
        "fields": f'{{"intention": "{intention}"}}'})


def test_push_new_rows_creates_docs(db, fs, fake, at):
    habit(db, at, T1)
    entry(db, at, T1)
    report = sync_once(db, fs, "alice")
    assert report.pushed["habits"] == 1 and report.pushed["entries"] == 1
    doc = fake.get("users/alice/entries/2026-12-09_morning")
    assert doc["promptText"] == "What matters?" and doc["updatedAt"] == T1 and "syncedAt" in doc
    assert fake.get("users/alice/habits/h1")["startDate"] == "2026-12-01"
    assert row(db, "entries", "2026-12-09_morning")["dirty"] == 0
    assert row(db, "habits", "h1")["dirty"] == 0


def test_pull_phone_doc_creates_local_row(db, fs, fake):
    phone_entry(fake, T2)
    report = sync_once(db, fs, "alice")
    assert report.pulled["entries"] == 1
    r = row(db, "entries", "2026-12-09_morning")
    assert r["dirty"] == 0 and r["device"] == "android" and r["fields"] == '{"intention": "phone"}'


def test_remote_newer_wins_over_dirty_local(db, fs, fake, at):
    entry(db, at, T2, "web")
    phone_entry(fake, T3, "phone")
    sync_once(db, fs, "alice")
    r = row(db, "entries", "2026-12-09_morning")
    assert '"phone"' in r["fields"] and r["dirty"] == 0 and r["updated_at"] == T3
    assert fake.get("users/alice/entries/2026-12-09_morning")["updatedAt"] == T3


def test_local_newer_overwrites_remote(db, fs, fake, at):
    phone_entry(fake, T2, "phone")
    entry(db, at, T3, "web")
    sync_once(db, fs, "alice")
    assert '"web"' in fake.get("users/alice/entries/2026-12-09_morning")["fields"]
    r = row(db, "entries", "2026-12-09_morning")
    assert '"web"' in r["fields"] and r["dirty"] == 0


def test_tie_keeps_local_and_clears_dirty(db, fs, fake, at):
    phone_entry(fake, T2, "phone")
    entry(db, at, T2, "web")
    sync_once(db, fs, "alice")
    r = row(db, "entries", "2026-12-09_morning")
    assert '"web"' in r["fields"] and r["dirty"] == 0


def test_tombstone_round_trip(db, fs, fake, at):
    habit(db, at, T1)
    sync_once(db, fs, "alice")
    at(T2)
    with db.connect() as conn:
        store.soft_delete(conn, "habits", "h1")
    sync_once(db, fs, "alice")
    assert fake.get("users/alice/habits/h1")["deleted"] is True

    entry(db, at, T1)
    sync_once(db, fs, "alice")
    phone_entry(fake, T3, deleted=True)
    sync_once(db, fs, "alice")
    with db.connect() as conn:
        assert store.list_rows(conn, "entries") == []
    sync_once(db, fs, "alice")
    with db.connect() as conn:
        assert store.list_rows(conn, "entries") == []
        assert store.list_rows(conn, "habits") == []
    assert fake.get("users/alice/entries/2026-12-09_morning")["deleted"] is True


def test_edit_during_sync_stays_dirty(db, fs, fake, at):
    entry(db, at, T1, "first")
    fake.before_commit = lambda: entry(db, at, T2, "second")
    sync_once(db, fs, "alice")
    r = row(db, "entries", "2026-12-09_morning")
    assert r["dirty"] == 1 and r["updated_at"] == T2
    report = sync_once(db, fs, "alice")
    assert report.pushed["entries"] == 1
    assert '"second"' in fake.get("users/alice/entries/2026-12-09_morning")["fields"]
    assert row(db, "entries", "2026-12-09_morning")["dirty"] == 0


def test_precondition_failure_leaves_dirty(db, fs, fake, at):
    phone_entry(fake, T1, "old")
    sync_once(db, fs, "alice")
    entry(db, at, T2, "web")
    fake.before_commit = lambda: phone_entry(fake, T3, "phone")
    report = sync_once(db, fs, "alice")
    assert report.pushed["entries"] == 0
    r = row(db, "entries", "2026-12-09_morning")
    # The same sync's pull may already settle it; either way the phone's later edit must win.
    sync_once(db, fs, "alice")
    r = row(db, "entries", "2026-12-09_morning")
    assert '"phone"' in r["fields"] and r["dirty"] == 0 and r["updated_at"] == T3
    assert '"phone"' in fake.get("users/alice/entries/2026-12-09_morning")["fields"]


def test_precondition_failure_with_older_phone_write_repushes(db, fs, fake, at):
    phone_entry(fake, T1, "old")
    sync_once(db, fs, "alice")
    entry(db, at, T3, "web")
    fake.before_commit = lambda: phone_entry(fake, T2, "phone")
    sync_once(db, fs, "alice")
    assert row(db, "entries", "2026-12-09_morning")["dirty"] == 1
    sync_once(db, fs, "alice")
    assert '"web"' in fake.get("users/alice/entries/2026-12-09_morning")["fields"]
    assert row(db, "entries", "2026-12-09_morning")["dirty"] == 0


def test_cursor_incremental(db, fs, fake, at):
    habit(db, at, T1)
    phone_entry(fake, T2)
    sync_once(db, fs, "alice")
    assert get_meta(db, "cursor.entries") is not None
    writes = fake.writes
    report = sync_once(db, fs, "alice")
    assert sum(report.pushed.values()) == 0 and sum(report.pulled.values()) == 0
    assert fake.writes == writes


def test_forget_sync_state_marks_all_dirty_and_clears_cursors(db, fs, fake, at):
    habit(db, at, T1)
    entry(db, at, T1)
    sync_once(db, fs, "alice")
    set_meta(db, "other", "keep")
    with db.connect() as conn:
        forget_sync_state(conn)
    assert get_meta(db, "cursor.entries") is None and get_meta(db, "cursor.habits") is None
    assert get_meta(db, "other") == "keep"
    assert row(db, "entries", "2026-12-09_morning")["dirty"] == 1
    assert row(db, "habits", "h1")["dirty"] == 1


def test_checkin_before_habit_pulled(db, fs, fake):
    fake.phone_write("users/alice/checkins/hx_2026-12-09", {
        "id": "hx_2026-12-09", "createdAt": T1, "updatedAt": T1, "deleted": False, "device": "android",
        "habitId": "hx", "date": "2026-12-09", "value": 1.0})
    report = sync_once(db, fs, "alice")
    assert report.pulled["checkins"] == 1
    assert row(db, "checkins", "hx_2026-12-09")["value"] == 1.0


def test_malformed_phone_doc_is_skipped(db, fs, fake):
    fake.phone_write("users/alice/habits/bad", {"id": "bad", "updatedAt": T1})
    phone_entry(fake, T2)
    report = sync_once(db, fs, "alice")
    assert report.pulled["entries"] == 1 and report.pulled["habits"] == 0
    assert row(db, "habits", "bad") is None


def test_doc_in_same_millisecond_as_cursor_is_pulled(db, fs, fake):
    phone_entry(fake, T1, id="2026-12-08_morning")
    sync_once(db, fs, "alice")
    cursor = get_meta(db, "cursor.entries")
    # Another device's commit lands in the same millisecond, after our read.
    fake.phone_write("users/alice/entries/2026-12-09_morning", {
        "id": "2026-12-09_morning", "createdAt": T2, "updatedAt": T2, "deleted": False, "device": "android",
        "date": "2026-12-09", "slot": "morning", "fields": "{}"}, at=cursor)
    sync_once(db, fs, "alice")
    assert row(db, "entries", "2026-12-09_morning") is not None


def test_service_failure_raises_and_keeps_rows_dirty(db, fs, fake, at):
    from app.cloud.firestore import FirestoreError
    entry(db, at, T1)
    habit(db, at, T1)
    fake.fail_commits = 8  # RESOURCE_EXHAUSTED: daily quota
    with pytest.raises(FirestoreError):
        sync_once(db, fs, "alice")
    assert row(db, "entries", "2026-12-09_morning")["dirty"] == 1
