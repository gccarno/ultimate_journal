from app.core.db import Database


def test_schema_creates_tables(tmp_path):
    db = Database(tmp_path / "x.db")
    db.init()
    with db.connect() as conn:
        names = {r["name"] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        version = conn.execute("PRAGMA user_version").fetchone()[0]
    assert {"entries", "habits", "checkins", "thought_records", "prompts", "worksheets"} <= names
    assert version == 5


def test_health(client):
    r = client.get("/api/health")
    assert r.status_code == 200
    assert r.json() == {"ok": True}


def test_rejects_foreign_host(client):
    r = client.get("/api/health", headers={"Host": "evil.com"})
    assert r.status_code == 400


def test_v1_db_upgrades_to_v2(tmp_path):
    import sqlite3
    path = tmp_path / "old.db"
    conn = sqlite3.connect(path)
    from app.core.db import SCHEMA  # the Phase 1 tables, as a v1 file has them
    conn.executescript(SCHEMA + "PRAGMA user_version = 1;")
    conn.close()
    db = Database(path)
    db.init()
    with db.connect() as conn:
        names = {r["name"] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        assert conn.execute("PRAGMA user_version").fetchone()[0] == 5
    assert {"sync_meta", "cloud_account"} <= names


V2_HABITS = """CREATE TABLE habits (
    id TEXT PRIMARY KEY, created_at TEXT NOT NULL, updated_at TEXT NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0, dirty INTEGER NOT NULL DEFAULT 1, device TEXT NOT NULL DEFAULT 'web',
    name TEXT NOT NULL, kind TEXT NOT NULL, unit TEXT, target REAL, frequency TEXT NOT NULL,
    per_week INTEGER, start_date TEXT NOT NULL, archived INTEGER NOT NULL DEFAULT 0, sort INTEGER NOT NULL DEFAULT 0
);"""


def test_migrates_v2_db_adds_polarity_and_color(tmp_path):
    import sqlite3
    path = tmp_path / "v2.db"
    conn = sqlite3.connect(path)
    conn.executescript(V2_HABITS + "PRAGMA user_version = 2;")
    conn.execute("INSERT INTO habits (id, created_at, updated_at, name, kind, frequency, start_date) "
                 "VALUES ('h1', 't', 't', 'Walk', 'boolean', 'daily', '2026-12-01')")
    conn.commit()
    conn.close()
    db = Database(path)
    db.init()
    db.init()  # idempotent
    with db.connect() as conn:
        assert conn.execute("PRAGMA user_version").fetchone()[0] == 5
        row = conn.execute("SELECT polarity, color, name FROM habits WHERE id = 'h1'").fetchone()
    assert (row["polarity"], row["color"], row["name"]) == ("good", None, "Walk")


def test_new_db_has_polarity_check(tmp_path):
    import sqlite3

    import pytest
    db = Database(tmp_path / "n.db")
    db.init()
    with db.connect() as conn, pytest.raises(sqlite3.IntegrityError):
        conn.execute("INSERT INTO habits (id, created_at, updated_at, name, kind, frequency, start_date, polarity) "
                     "VALUES ('h1', 't', 't', 'Walk', 'boolean', 'daily', '2026-12-01', 'meh')")


def test_upgrade_to_v4_adds_worksheets_and_keeps_rows(tmp_path):
    db = Database(tmp_path / "v3.db")
    db.init()
    with db.connect() as conn:  # a v3 file: everything but the worksheets table
        conn.executescript("DROP TABLE worksheets; PRAGMA user_version = 3;")
        conn.execute("INSERT INTO entries (id, created_at, updated_at, date, slot, fields) "
                     "VALUES ('2026-12-09_morning', 't', 't', '2026-12-09', 'morning', '{\"answer\": \"x\"}')")
    db.init()
    with db.connect() as conn:
        assert conn.execute("SELECT COUNT(*) FROM worksheets").fetchone()[0] == 0
        assert conn.execute("SELECT fields FROM entries").fetchone()[0] == '{"answer": "x"}'
        assert conn.execute("PRAGMA user_version").fetchone()[0] == 5
