FULL = {
    "date": "2026-12-09", "entry_id": "2026-12-09_evening",
    "situation": "Boss asked for a meeting", "automatic_thought": "I'm getting fired",
    "emotions": [{"name": "anxious", "before": 80, "after": 40}],
    "distortions": ["catastrophizing", "fortune_telling"],
    "evidence_for": "Short message", "evidence_against": "Good review last month",
    "balanced_thought": "It's probably about the project",
}


def test_distortions_listed(client):
    ds = client.get("/api/distortions").json()
    assert len(ds) == 11 and ds[0]["id"] == "all_or_nothing" and ds[0]["name"]


def test_create_minimal_record(client):
    r = client.post("/api/thought-records", json={"date": "2026-12-09", "automatic_thought": "ugh"})
    assert r.status_code == 200
    t = r.json()
    assert t["situation"] == "" and t["emotions"] == [] and t["distortions"] == [] and t["entry_id"] is None


def test_full_record_round_trip(client):
    t = client.post("/api/thought-records", json=FULL).json()
    got = client.get(f"/api/thought-records/{t['id']}").json()
    for k, v in FULL.items():
        assert got[k] == v


def test_update_record(client):
    t = client.post("/api/thought-records", json=FULL).json()
    u = client.put(f"/api/thought-records/{t['id']}", json={**FULL, "balanced_thought": "new"}).json()
    assert u["balanced_thought"] == "new" and u["created_at"] == t["created_at"]
    assert client.put("/api/thought-records/nope", json=FULL).status_code == 404


def test_unknown_distortion_422(client):
    assert client.post("/api/thought-records", json={**FULL, "distortions": ["made_up"]}).status_code == 422


def test_emotion_out_of_range_422(client):
    bad = {**FULL, "emotions": [{"name": "sad", "before": 101, "after": None}]}
    assert client.post("/api/thought-records", json=bad).status_code == 422


def test_missing_thought_422(client):
    assert client.post("/api/thought-records", json={"date": "2026-12-09"}).status_code == 422


def test_linked_to_entry(client):
    t = client.post("/api/thought-records", json=FULL).json()
    assert t["entry_id"] == "2026-12-09_evening"


def test_list_by_range(client):
    client.post("/api/thought-records", json=FULL)
    client.post("/api/thought-records", json={**FULL, "date": "2026-11-01"})
    got = client.get("/api/thought-records?start=2026-12-01&end=2026-12-31").json()
    assert [t["date"] for t in got] == ["2026-12-09"]


def test_delete(client):
    t = client.post("/api/thought-records", json=FULL).json()
    assert client.delete(f"/api/thought-records/{t['id']}").status_code == 204
    assert client.get(f"/api/thought-records/{t['id']}").status_code == 404
