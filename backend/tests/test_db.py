from app.core.db import Database


def test_schema_creates_tables(tmp_path):
    db = Database(tmp_path / "x.db")
    db.init()
    with db.connect() as conn:
        names = {r["name"] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        version = conn.execute("PRAGMA user_version").fetchone()[0]
    assert {"entries", "habits", "checkins", "thought_records", "prompts"} <= names
    assert version == 2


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
        assert conn.execute("PRAGMA user_version").fetchone()[0] == 2
    assert {"sync_meta", "cloud_account"} <= names
