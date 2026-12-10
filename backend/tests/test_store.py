import pytest

from app.core import clock, store
from app.core.db import Database


@pytest.fixture
def conn(tmp_path):
    db = Database(tmp_path / "s.db")
    db.init()
    with db.connect() as c:
        yield c


ENTRY = {"date": "2026-12-09", "slot": "morning", "mood": 6, "fields": {"intention": "focus"}}


def test_upsert_insert_then_update_keeps_created_at(conn, monkeypatch):
    monkeypatch.setattr(clock, "now_iso", lambda: "2026-12-09T07:00:00.000Z")
    row = store.upsert(conn, "entries", "2026-12-09_morning", ENTRY)
    assert row["created_at"] == row["updated_at"] == "2026-12-09T07:00:00.000Z"
    assert row["dirty"] == 1 and row["device"] == "web" and row["deleted"] == 0
    monkeypatch.setattr(clock, "now_iso", lambda: "2026-12-09T08:00:00.000Z")
    row = store.upsert(conn, "entries", "2026-12-09_morning", {**ENTRY, "mood": 7})
    assert row["created_at"] == "2026-12-09T07:00:00.000Z"
    assert row["updated_at"] == "2026-12-09T08:00:00.000Z"
    assert row["mood"] == 7


def test_json_round_trip(conn):
    store.upsert(conn, "entries", "e1", ENTRY)
    assert store.get(conn, "entries", "e1")["fields"] == {"intention": "focus"}


def test_soft_delete_hides_from_list(conn):
    store.upsert(conn, "entries", "e1", ENTRY)
    assert store.soft_delete(conn, "entries", "e1") is True
    assert store.list_rows(conn, "entries") == []
    assert store.get(conn, "entries", "e1")["deleted"] == 1
    assert store.soft_delete(conn, "entries", "missing") is False


def test_include_deleted(conn):
    store.upsert(conn, "entries", "e1", ENTRY)
    store.soft_delete(conn, "entries", "e1")
    assert len(store.list_rows(conn, "entries", include_deleted=True)) == 1


def test_list_where_and_order(conn):
    store.upsert(conn, "entries", "b", {**ENTRY, "date": "2026-12-10"})
    store.upsert(conn, "entries", "a", ENTRY)
    rows = store.list_rows(conn, "entries", "date >= ?", ("2026-12-01",), order="date")
    assert [r["id"] for r in rows] == ["a", "b"]


def test_unknown_table_rejected(conn):
    with pytest.raises(ValueError):
        store.upsert(conn, "users; DROP TABLE entries", "x", {})


def test_upsert_after_delete_revives(conn):
    store.upsert(conn, "entries", "e1", ENTRY)
    store.soft_delete(conn, "entries", "e1")
    assert store.upsert(conn, "entries", "e1", ENTRY)["deleted"] == 0
