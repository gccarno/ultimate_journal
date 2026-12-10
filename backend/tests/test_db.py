from app.core.db import Database


def test_schema_creates_tables(tmp_path):
    db = Database(tmp_path / "x.db")
    db.init()
    with db.connect() as conn:
        names = {r["name"] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table'")}
        version = conn.execute("PRAGMA user_version").fetchone()[0]
    assert {"entries", "habits", "checkins", "thought_records", "prompts"} <= names
    assert version == 1


def test_health(client):
    r = client.get("/api/health")
    assert r.status_code == 200
    assert r.json() == {"ok": True}


def test_rejects_foreign_host(client):
    r = client.get("/api/health", headers={"Host": "evil.com"})
    assert r.status_code == 400
