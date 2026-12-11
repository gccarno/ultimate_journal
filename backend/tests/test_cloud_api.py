import httpx
import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from tests.fake_firestore import FakeFirestore

D = "2026-12-09"


@pytest.fixture
def fake():
    return FakeFirestore()


def make_client(tmp_path, fake, monkeypatch, configured=True):
    monkeypatch.setenv("JOURNAL_SYNC_INTERVAL", "0")
    if configured:
        monkeypatch.setenv("JOURNAL_FIREBASE_API_KEY", "test-key")
        monkeypatch.setenv("JOURNAL_FIREBASE_PROJECT", "test-project")
        monkeypatch.setenv("JOURNAL_FIREBASE_AUTH_DOMAIN", "test-project.firebaseapp.com")
        monkeypatch.setenv("JOURNAL_FIREBASE_APP_ID", "1:2:web:3")
    else:
        for k in ("API_KEY", "PROJECT", "AUTH_DOMAIN", "APP_ID"):
            monkeypatch.delenv(f"JOURNAL_FIREBASE_{k}", raising=False)
    app = create_app(db_path=tmp_path / "t.db", static_dir=tmp_path / "none",
                     cloud_http=httpx.Client(transport=fake.transport()))
    return TestClient(app)


@pytest.fixture
def client(tmp_path, fake, monkeypatch):
    with make_client(tmp_path, fake, monkeypatch) as c:
        yield c


def save_entry(client, slot="morning"):
    r = client.put(f"/api/entries/{D}/{slot}", json={"prompt_id": "p1", "prompt_text": "What matters?",
                                                    "fields": {"intention": "walk"}})
    assert r.status_code == 200


def connect(client, uid="alice", rt=None):
    return client.post("/api/cloud/session", json={"idToken": f"good-{uid}", "refreshToken": rt or f"rt-{uid}"})


def test_status_unconfigured(tmp_path, fake, monkeypatch):
    with make_client(tmp_path, fake, monkeypatch, configured=False) as c:
        s = c.get("/api/cloud/status").json()
        assert s["configured"] is False and s["firebase"] is None and s["connected"] is False
        assert connect(c).status_code == 409


def test_status_configured_exposes_web_config(client):
    s = client.get("/api/cloud/status").json()
    assert s["configured"] is True and s["connected"] is False
    assert s["firebase"] == {"apiKey": "test-key", "authDomain": "test-project.firebaseapp.com",
                             "projectId": "test-project", "appId": "1:2:web:3"}


def test_connect_bad_token_401(client):
    r = client.post("/api/cloud/session", json={"idToken": "bad", "refreshToken": "rt-alice"})
    assert r.status_code == 401


def test_connect_then_sync_pushes_entry(client, fake):
    save_entry(client)
    assert client.get("/api/cloud/status").json()["pending"] == 1
    r = connect(client)
    assert r.status_code == 200
    body = r.json()
    assert body["connected"] is True and body["email"] == "alice@example.com"
    assert "rt-alice" not in r.text
    r = client.post("/api/cloud/sync")
    assert r.status_code == 200
    out = r.json()
    assert out["pushed"]["entries"] == 1
    assert out["status"]["pending"] == 0 and out["status"]["lastSync"] is not None
    assert fake.get(f"users/alice/entries/{D}_morning")["promptText"] == "What matters?"
    assert "rt-alice" not in r.text and "rt-alice" not in client.get("/api/cloud/status").text


def test_sync_not_connected_409(client):
    assert client.post("/api/cloud/sync").status_code == 409


def test_switch_account_repushes_everything(client, fake):
    save_entry(client, "morning")
    save_entry(client, "evening")
    connect(client, "alice")
    client.post("/api/cloud/sync")
    connect(client, "bob")
    r = client.post("/api/cloud/sync")
    assert r.json()["pushed"]["entries"] == 2
    assert set(fake.collection("bob", "entries")) == {f"{D}_morning", f"{D}_evening"}


def test_reconnect_same_account_keeps_cursors(client, fake):
    save_entry(client)
    connect(client)
    client.post("/api/cloud/sync")
    connect(client)
    assert client.post("/api/cloud/sync").json()["pushed"]["entries"] == 0


def test_revoked_refresh_token_401_and_last_error(client):
    save_entry(client)
    connect(client, rt="bad")
    r = client.post("/api/cloud/sync")
    assert r.status_code == 401
    s = client.get("/api/cloud/status").json()
    assert "sign in again" in s["lastError"] and s["connected"] is True


def test_disconnect_keeps_local_data(client):
    save_entry(client)
    connect(client)
    client.post("/api/cloud/sync")
    assert client.delete("/api/cloud/session").status_code == 204
    assert client.get("/api/cloud/status").json()["connected"] is False
    assert client.get(f"/api/days/{D}").json()["morning"]["fields"]["intention"] == "walk"


def test_background_loop_survives_revoked_token(tmp_path, fake):
    import time

    from app.cloud.service import CloudService
    from app.core.db import Database

    db = Database(tmp_path / "loop.db")
    db.init()
    svc = CloudService(db, "test-key", "test-project", http=httpx.Client(transport=fake.transport()),
                       interval=0.02)
    svc.connect("good-alice", "bad")
    svc.start()
    thread = svc._thread
    time.sleep(0.2)
    refreshes = fake.refreshes
    assert thread.is_alive()
    assert "sign in again" in svc.status()["lastError"]
    assert refreshes <= 12  # one attempt per interval, not a tight loop
    svc.stop()
    thread.join(1)
    assert not thread.is_alive()


def test_cross_site_writes_refused(client):
    evil = {"Origin": "https://evil.example"}
    r = client.post("/api/cloud/session", json={"idToken": "good-mallory", "refreshToken": "rt-mallory"}, headers=evil)
    assert r.status_code == 403
    assert client.get("/api/cloud/status").json()["connected"] is False
    assert client.put(f"/api/entries/{D}/morning", json={"fields": {}}, headers=evil).status_code == 403
    assert client.get("/api/cloud/status", headers=evil).status_code == 200
    ok = {"Origin": "http://testserver"}
    assert connect(client).status_code == 200
    assert client.post("/api/cloud/sync", headers=ok).status_code == 200


def test_other_local_port_and_same_site_refused(client):
    body = {"idToken": "good-mallory", "refreshToken": "rt-mallory"}
    assert client.post("/api/cloud/session", json=body, headers={"Origin": "http://testserver:3000"}).status_code == 403
    assert client.post("/api/cloud/session", json=body, headers={"Sec-Fetch-Site": "same-site"}).status_code == 403
    assert client.post("/api/cloud/session", json=body,
                       headers={"Origin": "http://testserver", "Sec-Fetch-Site": "same-origin"}).status_code == 200


def test_sign_out_then_other_account_repushes_everything(client, fake):
    save_entry(client)
    connect(client, "alice")
    client.post("/api/cloud/sync")
    client.delete("/api/cloud/session")
    connect(client, "bob")
    assert client.post("/api/cloud/sync").json()["pushed"]["entries"] == 1
    assert set(fake.collection("bob", "entries")) == {f"{D}_morning"}


def test_sign_out_then_same_account_keeps_cursors(client):
    save_entry(client)
    connect(client, "alice")
    client.post("/api/cloud/sync")
    client.delete("/api/cloud/session")
    connect(client, "alice")
    assert client.post("/api/cloud/sync").json()["pushed"]["entries"] == 0


def test_quota_error_502_and_last_error(client, fake):
    save_entry(client)
    connect(client)
    fake.fail_commits = 8
    assert client.post("/api/cloud/sync").status_code == 502
    assert client.get("/api/cloud/status").json()["lastError"]


def test_offline_sync_503(tmp_path, monkeypatch):
    def offline(request):
        raise httpx.ConnectError("getaddrinfo failed", request=request)
    monkeypatch.setenv("JOURNAL_SYNC_INTERVAL", "0")
    monkeypatch.setenv("JOURNAL_FIREBASE_API_KEY", "k")
    monkeypatch.setenv("JOURNAL_FIREBASE_PROJECT", "p")
    app = create_app(db_path=tmp_path / "o.db", static_dir=tmp_path / "none",
                     cloud_http=httpx.Client(transport=httpx.MockTransport(offline)))
    with TestClient(app) as c:
        with app.state.db.connect() as conn:
            from app.cloud.auth import save_account
            save_account(conn, "alice", None, "rt-alice")
        r = c.post("/api/cloud/sync")
        assert r.status_code == 503 and "reach" in r.json()["detail"]
        assert "reach" in c.get("/api/cloud/status").json()["lastError"]
