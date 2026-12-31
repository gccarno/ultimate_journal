import re

import pytest

from app.core.content import load_content
from app.core.db import Database
from app.core.quotes import OwnQuote, pick_quote
from app.main import REPO_ROOT

D = "2026-12-27"


def own(id, start, created="2026-12-01T00:00:00.000Z"):
    return OwnQuote(id=id, start_date=start, created_at=created)


def add(client, **kw):
    return client.post("/api/quotes", json={"text": "Mine", "author": "Me", "slot": "both", "start_date": D, **kw})


def test_no_repeat_until_every_quote_has_shown():
    ids = [f"b{i}" for i in range(30)]
    seen = [pick_quote(ids, [], f"2026-11-{d:02d}") for d in range(1, 31)]
    assert sorted(seen) == sorted(ids)
    assert pick_quote(ids, [], "2026-12-01") == seen[0]


def test_a_quote_shows_the_day_it_is_added_and_leaves_earlier_days_alone():
    ids = ["b0", "b1", "b2"]
    mine = [own("o1", D, "a"), own("o2", D, "b")]
    assert pick_quote(ids, mine, D) == "o2"
    assert pick_quote(ids, mine, "2026-12-26") == pick_quote(ids, [], "2026-12-26")
    later = {pick_quote(ids, mine, f"2026-12-{d}") for d in range(28, 32)} | {pick_quote(ids, mine, "2027-01-01")}
    assert later == {"b0", "b1", "b2", "o1", "o2"}


def test_nothing_to_pick():
    assert pick_quote([], [], D) is None
    assert pick_quote([], [own("o1", "2026-12-28")], D) is None


def test_built_in_quotes_are_complete_and_sourced():
    quotes = load_content(REPO_ROOT / "content").quotes
    for slot in ("morning", "evening"):
        assert sum(q.slot == slot for q in quotes) == 30
    assert len({q.text for q in quotes}) == len(quotes)
    assert all(q.author.strip() and q.source.strip() and q.text == q.text.strip() for q in quotes)
    assert max(len(q.text) for q in quotes) <= 180
    assert not any(re.search(r"--|\[|\(|\s\s", q.text) for q in quotes)


def test_day_carries_a_quote_per_slot(client):
    day = client.get(f"/api/days/{D}").json()["quotes"]
    assert day["morning"]["slot"] == "morning" and day["evening"]["slot"] == "evening"
    assert day["morning"]["author"] and day["morning"]["source"] and day["morning"]["builtin"]


def test_add_shows_today_in_its_slots(client):
    r = add(client, text="  Mine  ", author=" ")
    assert r.status_code == 200 and r.json()["text"] == "Mine" and r.json()["author"] == "" and not r.json()["builtin"]
    quotes = client.get(f"/api/days/{D}").json()["quotes"]
    assert quotes["morning"]["text"] == quotes["evening"]["text"] == "Mine"
    add(client, text="Night", slot="evening")
    quotes = client.get(f"/api/days/{D}").json()["quotes"]
    assert (quotes["morning"]["text"], quotes["evening"]["text"]) == ("Mine", "Night")


def test_pause_edit_delete(client):
    before = client.get(f"/api/days/{D}").json()["quotes"]
    q = add(client).json()
    url = f"/api/quotes/{q['id']}"
    assert client.patch(url, json={"active": False}).json()["active"] is False
    assert client.get(f"/api/days/{D}").json()["quotes"] == before
    edited = client.patch(url, json={"active": True, "text": "New", "author": "", "slot": "morning"}).json()
    assert (edited["text"], edited["author"], edited["slot"]) == ("New", "", "morning")
    assert client.get(f"/api/days/{D}").json()["quotes"]["morning"]["text"] == "New"
    assert client.delete(url).status_code == 204
    assert client.get(f"/api/days/{D}").json()["quotes"] == before
    assert client.patch(url, json={"text": "x"}).status_code == 404
    assert all(x["builtin"] for x in client.get("/api/quotes").json())


@pytest.mark.parametrize("bad", [{"text": "  "}, {"slot": "noon"}, {"start_date": "27/12/2026"}])
def test_bad_quote_422(client, bad):
    assert add(client, **bad).status_code == 422


def test_built_in_quotes_cannot_be_changed(client):
    id = client.get("/api/quotes").json()[0]["id"]
    assert client.patch(f"/api/quotes/{id}", json={"text": "x"}).status_code == 403
    assert client.delete(f"/api/quotes/{id}").status_code == 403


def test_backup_keeps_own_quotes(client):
    q = add(client).json()
    client.patch(f"/api/quotes/{q['id']}", json={"active": False})
    dump = client.get("/api/export/json").json()
    assert dump["quotes"][0]["start_date"] == D
    client.delete(f"/api/quotes/{q['id']}")
    dump["quotes"][0]["id"] = "restored"
    assert client.post("/api/import/json", json=dump).status_code == 200
    assert [(x["id"], x["active"]) for x in client.get("/api/quotes").json() if not x["builtin"]] == [("restored", False)]


def test_upgrade_to_v6_adds_quotes_and_keeps_rows(tmp_path):
    db = Database(tmp_path / "v5.db")
    db.init()
    with db.connect() as conn:
        conn.executescript("DROP TABLE quotes; PRAGMA user_version = 5;")
        conn.execute("INSERT INTO entries (id, created_at, updated_at, date, slot) "
                     "VALUES ('2026-12-09_morning', 't', 't', '2026-12-09', 'morning')")
    db.init()
    with db.connect() as conn:
        assert conn.execute("SELECT COUNT(*) FROM quotes").fetchone()[0] == 0
        assert conn.execute("SELECT COUNT(*) FROM entries").fetchone()[0] == 1
        assert conn.execute("PRAGMA user_version").fetchone()[0] == 6
