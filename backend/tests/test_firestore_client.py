from datetime import datetime, timezone

import httpx
import pytest

from app.cloud.auth import AuthError, TokenSource, verify
from app.cloud.firestore import FAILED_PRECONDITION, OK, Firestore, FirestoreError, decode, encode
from tests.fake_firestore import PROJECT, FakeFirestore


@pytest.fixture
def fake():
    return FakeFirestore()


@pytest.fixture
def http(fake):
    return httpx.Client(transport=fake.transport())


def client(http, rt="rt-alice"):
    return Firestore(http, PROJECT, TokenSource(http, "key", rt))


@pytest.mark.parametrize("v", [None, True, False, 3, 2.5, "hi", [1, "a", None], {"a": {"b": [1.0]}},
                               datetime(2026, 12, 9, 7, 30, 1, 123000, tzinfo=timezone.utc)])
def test_encode_decode_round_trip(v):
    assert decode(encode(v)) == v


def test_batch_write_reports_each_write(fake, http):
    fs = client(http)
    names = [fs.name(f"users/alice/habits/h{i}") for i in range(3)]
    for n in names:
        fake.phone_write(n.split("documents/", 1)[1], {"name": "x"})
    docs = fs.batch_get(names)
    writes = [Firestore.set(names[0], {"name": "a"}, update_time=docs[names[0]]["updateTime"]),
              Firestore.set(names[1], {"name": "b"}, update_time="2020-01-01T00:00:00Z"),
              Firestore.set(names[2], {"name": "c"}, update_time=docs[names[2]]["updateTime"])]
    assert fs.batch_write(writes) == [OK, FAILED_PRECONDITION, OK]
    assert fake.get("users/alice/habits/h0")["name"] == "a"
    assert fake.get("users/alice/habits/h1")["name"] == "x"
    assert fake.get("users/alice/habits/h2")["name"] == "c"


def test_delete_is_denied(fake, http):
    fs = client(http)
    fake.phone_write("users/alice/habits/h", {"name": "x"})
    with pytest.raises(FirestoreError, match="PERMISSION_DENIED"):
        fs.batch_write([Firestore.delete(fs.name("users/alice/habits/h"))])
    assert fake.get("users/alice/habits/h") is not None


def test_write_under_other_uid_denied(http):
    fs = client(http)
    with pytest.raises(FirestoreError, match="PERMISSION_DENIED"):
        fs.batch_write([Firestore.set(fs.name("users/bob/habits/h"), {"name": "x"})])


def test_query_since(fake, http):
    fs = client(http)
    fs.batch_write([Firestore.set(fs.name("users/alice/entries/a"), {"n": 1}, server_time="syncedAt")])
    fs.batch_write([Firestore.set(fs.name("users/alice/entries/b"), {"n": 2}, server_time="syncedAt")])
    docs = fs.query_since("users/alice", "entries", "syncedAt", None)
    assert [d["name"].rsplit("/", 1)[1] for d in docs] == ["a", "b"]
    last = docs[-1]["fields"]["syncedAt"]["timestampValue"]
    # >= the cursor: the boundary doc comes back (harmless), nothing older does.
    assert [d["name"].rsplit("/", 1)[1] for d in fs.query_since("users/alice", "entries", "syncedAt", last)] == ["b"]


def test_verify_bad_token(http):
    with pytest.raises(AuthError):
        verify(http, "key", "bad")
    assert verify(http, "key", "good-alice") == {"uid": "alice", "email": "alice@example.com"}


def test_token_source_refreshes_once(fake, http):
    ts = TokenSource(http, "key", "rt-alice")
    assert ts() == "id-alice"
    assert ts() == "id-alice"
    assert fake.refreshes == 1


def test_token_source_bad_refresh(http):
    with pytest.raises(AuthError):
        TokenSource(http, "key", "bad")()
