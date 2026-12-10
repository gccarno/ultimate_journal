D1, D2 = "2026-12-08", "2026-12-09"


def _save(client, date, slot, prompt=None, **body):
    if prompt:
        body.setdefault("prompt_id", prompt["id"])
        body.setdefault("prompt_text", prompt["text"])
    body.setdefault("fields", {"answer": "hi"})
    return client.put(f"/api/entries/{date}/{slot}", json=body)


def test_empty_day_has_suggestions(client):
    day = client.get(f"/api/days/{D1}").json()
    assert day["date"] == D1 and day["morning"] is None and day["evening"] is None
    assert day["suggested"]["morning"]["slot"] == "morning"
    assert day["suggested"]["evening"]["slot"] == "evening"


def test_put_then_get_entry(client):
    sug = client.get(f"/api/days/{D1}").json()["suggested"]["morning"]
    r = _save(client, D1, "morning", sug, mood=6, fields={"intention": "focus", "answer": "a"})
    assert r.status_code == 200
    e = r.json()
    assert e["id"] == f"{D1}_morning" and e["mood"] == 6 and e["fields"]["intention"] == "focus"
    assert set(e) == {"id", "date", "slot", "mood", "prompt_id", "prompt_text", "fields", "created_at", "updated_at"}
    day = client.get(f"/api/days/{D1}").json()
    assert day["morning"]["prompt_text"] == sug["text"]
    assert day["suggested"]["morning"] is None


def test_first_save_requires_prompt(client):
    assert _save(client, D1, "morning").status_code == 422


def test_second_put_keeps_original_prompt(client):
    sug = client.get(f"/api/days/{D1}").json()["suggested"]["morning"]
    _save(client, D1, "morning", sug)
    r = _save(client, D1, "morning", mood=3, prompt_id="other", prompt_text="other text")
    assert r.json()["prompt_id"] == sug["id"] and r.json()["prompt_text"] == sug["text"]
    assert r.json()["mood"] == 3


def test_saved_entry_keeps_prompt_after_prompt_deleted(client):
    p = client.post("/api/prompts", json={"text": "My own prompt?", "slot": "evening", "technique": "values"}).json()
    _save(client, D1, "evening", p)
    assert client.delete(f"/api/prompts/{p['id']}").status_code == 204
    day = client.get(f"/api/days/{D1}").json()
    assert day["evening"]["prompt_text"] == "My own prompt?"
    assert all(x["id"] != p["id"] for x in client.get("/api/prompts?slot=evening").json())


def test_rotation_skips_recently_used(client):
    s1 = client.get(f"/api/days/{D1}").json()["suggested"]["morning"]
    _save(client, D1, "morning", s1)
    s2 = client.get(f"/api/days/{D2}").json()["suggested"]["morning"]
    assert s2["id"] != s1["id"]


def test_custom_prompt_is_candidate_and_deactivatable(client):
    p = client.post("/api/prompts", json={"text": "x", "slot": "morning", "technique": "values"}).json()
    assert p["builtin"] is False and p["active"] is True
    r = client.patch(f"/api/prompts/{p['id']}", json={"active": False})
    assert r.json()["active"] is False
    listed = {x["id"]: x for x in client.get("/api/prompts?slot=morning").json()}
    assert listed[p["id"]]["active"] is False


def test_mood_out_of_range_422(client):
    sug = client.get(f"/api/days/{D1}").json()["suggested"]["morning"]
    assert _save(client, D1, "morning", sug, mood=11).status_code == 422
    assert _save(client, D1, "morning", sug, mood=0).status_code == 422


def test_bad_date_422(client):
    assert client.get("/api/days/2026-13-01").status_code == 422
    assert client.get("/api/days/yesterday").status_code == 422
    assert client.put("/api/entries/2026-12-09/noon", json={"fields": {}}).status_code == 422


def test_builtin_prompt_patch_403(client):
    builtin = client.get("/api/prompts?slot=morning").json()[0]
    assert builtin["builtin"] is True
    assert client.patch(f"/api/prompts/{builtin['id']}", json={"active": False}).status_code == 403
    assert client.delete(f"/api/prompts/{builtin['id']}").status_code == 403


def test_delete_entry_hides_it(client):
    sug = client.get(f"/api/days/{D1}").json()["suggested"]["morning"]
    _save(client, D1, "morning", sug)
    assert client.delete(f"/api/entries/{D1}/morning").status_code == 204
    assert client.get(f"/api/days/{D1}").json()["morning"] is None
    assert client.get(f"/api/entries?start={D1}&end={D1}").json() == []


def test_list_entries_ordered(client):
    sug = client.get(f"/api/days/{D1}").json()["suggested"]
    _save(client, D2, "morning", sug["morning"])
    _save(client, D1, "evening", sug["evening"])
    _save(client, D1, "morning", sug["morning"])
    ids = [e["id"] for e in client.get(f"/api/entries?start={D1}&end={D2}").json()]
    assert ids == [f"{D1}_morning", f"{D1}_evening", f"{D2}_morning"]
