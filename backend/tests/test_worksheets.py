import httpx
import pytest

from app.cloud.auth import TokenSource
from app.cloud.firestore import Firestore
from app.cloud.sync import sync_once
from app.core import store
from tests.fake_firestore import PROJECT, FakeFirestore

D = "2026-12-24"
ANSWERS = {"subject": "I have to be perfect", "helps": "Careful work", "costs": "# I stall\nand worry",
           "balance": 35, "revised": "Good work can have flaws"}


def make(client, answers=ANSWERS, date=D):
    r = client.post("/api/worksheets", json={"template_id": "weigh_it_up", "date": date, "answers": answers})
    assert r.status_code == 200, r.text
    return r.json()


def from_phone(client, template_id, answers, id="w9"):
    """A row as sync would leave it, written by a newer app version."""
    with client.app.state.db.connect() as conn:
        store.upsert(conn, "worksheets", id, {"template_id": template_id, "date": D, "answers": answers})
    return id


def test_templates_are_served(client):
    t = client.get("/api/worksheet-templates").json()
    assert t[0]["id"] == "weigh_it_up"
    assert [f["kind"] for f in t[0]["fields"]] == ["text", "text", "text", "split", "text"]


def test_create_update_list_delete(client):
    w = make(client, {"subject": "Perfection"})
    assert client.get(f"/api/worksheets/{w['id']}").json()["answers"] == {"subject": "Perfection"}
    r = client.put(f"/api/worksheets/{w['id']}", json={"answers": ANSWERS})
    assert r.json()["answers"] == ANSWERS and r.json()["date"] == D
    assert [x["id"] for x in client.get(f"/api/worksheets?start={D}&end={D}").json()] == [w["id"]]
    assert client.get("/api/worksheets?start=2026-12-25&end=2026-12-31").json() == []
    assert client.delete(f"/api/worksheets/{w['id']}").status_code == 204
    assert client.get(f"/api/worksheets?start={D}&end={D}").json() == []
    # A late autosave must not bring a deleted worksheet back.
    assert client.put(f"/api/worksheets/{w['id']}", json={"answers": ANSWERS}).status_code == 404


@pytest.mark.parametrize("answers", [
    {"balance": 101}, {"balance": -1}, {"balance": "35"}, {"balance": True}, {"subject": 3}, {"nope": "x"}])
def test_bad_answers_refused(client, answers):
    body = {"template_id": "weigh_it_up", "date": D, "answers": answers}
    assert client.post("/api/worksheets", json=body).status_code == 422


ACTIVITIES = [{"activity": "Walk", "company": "Sam", "expected": 20, "actual": 60},
              {"activity": "# Cook\nsoup", "company": "", "expected": 40, "actual": None}]


def make_predict(client, rows):
    return client.post("/api/worksheets", json={"template_id": "predict_and_compare", "date": D,
                                                "answers": {"expectation": "No fun", "activities": rows}})


def test_rows_round_trip_with_columns_from_a_newer_version(client):
    rows = [*ACTIVITIES, {"activity": "Read", "added_later": "keep"}]
    assert make_predict(client, rows).json()["answers"]["activities"] == rows


@pytest.mark.parametrize("rows", ["x", ["x"], [{"activity": 1}], [{"activity": "a", "expected": 101}],
                                  [{"activity": "a", "actual": "60"}]])
def test_bad_rows_refused(client, rows):
    assert make_predict(client, rows).status_code == 422


def test_rows_export_as_a_quoted_list(client):
    make_predict(client, ACTIVITIES)
    md = client.get(f"/api/export/markdown?start={D}&end={D}").text
    assert ("**What will you try?**\n"
            "> - Walk; Who with: Sam; Expected satisfaction: 20; Actual satisfaction: 60\n"
            "> - # Cook soup; Expected satisfaction: 40\n") in md


def test_every_worksheet_saves_and_exports_every_answer(client):
    """Fill in each worksheet in the content file completely, whatever fields it has."""
    for t in client.get("/api/worksheet-templates").json():
        answers, expected = {}, [f"### {t['name']}"]
        for f in t["fields"]:
            if f["kind"] == "text":
                answers[f["id"]] = f"answer to {f['id']}"
                expected.append(f"**{f['label']}**\n> answer to {f['id']}")
            elif f["kind"] == "split":
                answers[f["id"]] = 30
                expected.append(f"{f['left']} 30, {f['right']} 70")
            else:
                cols = f["columns"] + (f["later"]["columns"] if f["later"] else [])
                answers[f["id"]] = [{c["id"]: 40 if c["kind"] == "rating" else "row text" for c in cols}]
                expected += [f"{c['label']}: 40" for c in cols if c["kind"] == "rating"] + ["> - row text"]
        r = client.post("/api/worksheets", json={"template_id": t["id"], "date": D, "answers": answers})
        assert r.status_code == 200 and r.json()["answers"] == answers, t["id"]
        md = client.get(f"/api/export/markdown?start={D}&end={D}").text
        for text in expected:
            assert text in md, (t["id"], text)
        client.delete(f"/api/worksheets/{r.json()['id']}")


def test_entry_link_survives_an_edit(client):
    w = client.post("/api/worksheets", json={"template_id": "weigh_it_up", "date": D, "entry_id": f"{D}_morning",
                                             "answers": {"subject": "a"}}).json()
    r = client.put(f"/api/worksheets/{w['id']}", json={"answers": {"subject": "b"}})
    assert r.json()["entry_id"] == f"{D}_morning"


def test_unknown_template_refused(client):
    assert client.post("/api/worksheets", json={"template_id": "x", "date": D}).status_code == 422


def test_answers_from_a_newer_version_survive_an_edit(client):
    id = from_phone(client, "weigh_it_up", {"subject": "a", "added_later": "keep me"})
    r = client.put(f"/api/worksheets/{id}", json={"answers": {"subject": "b"}})
    assert r.json()["answers"] == {"subject": "b", "added_later": "keep me"}


def test_unknown_worksheet_is_readable_but_not_editable(client):
    id = from_phone(client, "from_the_future", {"q": "a"})
    assert client.get(f"/api/worksheets/{id}").json()["answers"] == {"q": "a"}
    assert client.put(f"/api/worksheets/{id}", json={"answers": {}}).status_code == 422
    md = client.get(f"/api/export/markdown?start={D}&end={D}").text
    assert "### from_the_future" in md and "**q**\n> a" in md


def test_markdown_export(client):
    make(client)
    md = client.get(f"/api/export/markdown?start={D}&end={D}").text
    assert f"## {D} (Thursday)" in md
    assert "### Weigh it up\n\n**What are you weighing?**\n> I have to be perfect" in md
    assert "> # I stall\n> and worry" in md
    assert "**Split 100 points between the two sides:** Helps 35, Costs 65" in md


def test_backup_round_trip(client):
    w = make(client)
    from_phone(client, "from_the_future", {"q": ["a", 1]})
    dump = client.get("/api/export/json").json()
    client.delete(f"/api/worksheets/{w['id']}")
    assert client.post("/api/import/json", json=dump).json()["imported"]["worksheets"] == 2
    assert client.get(f"/api/worksheets/{w['id']}").json()["answers"] == ANSWERS


def test_backup_without_worksheets_still_imports(client):
    dump = client.get("/api/export/json").json()
    del dump["worksheets"]
    assert client.post("/api/import/json", json=dump).status_code == 200


def test_backup_with_bad_answer_refused(client):
    make(client)
    dump = client.get("/api/export/json").json()
    dump["worksheets"][0]["answers"]["balance"] = 500
    assert client.post("/api/import/json", json=dump).status_code == 422


def test_sync_round_trip(client):
    fake = FakeFirestore()
    http = httpx.Client(transport=fake.transport())
    fs = Firestore(http, PROJECT, TokenSource(http, "key", "rt-alice"))
    w = make(client)
    db = client.app.state.db
    assert sync_once(db, fs, "alice").pushed["worksheets"] == 1
    path = f"users/alice/worksheets/{w['id']}"
    doc = fake.get(path)
    assert doc["templateId"] == "weigh_it_up" and isinstance(doc["answers"], str)
    doc.pop("syncedAt")
    fake.phone_write(path, {**doc, "answers": '{"subject": "from phone"}', "updatedAt": "2099-01-01T00:00:00.000Z",
                            "device": "android"})
    sync_once(db, fs, "alice")
    assert client.get(f"/api/worksheets/{w['id']}").json()["answers"] == {"subject": "from phone"}
