D = "2026-12-09"


def _mk(client, **kw):
    body = {"name": "Meditate", "kind": "boolean", "frequency": "daily", "start_date": "2026-12-01", **kw}
    return client.post("/api/habits", json=body)


def test_create_boolean_and_numeric(client):
    b = _mk(client).json()
    n = _mk(client, name="Read", kind="numeric", target=30, unit="pages").json()
    assert b["kind"] == "boolean" and b["archived"] is False and b["start_date"] == "2026-12-01"
    assert n["target"] == 30 and n["unit"] == "pages"
    views = client.get(f"/api/habits?date={D}").json()
    assert {v["name"] for v in views} == {"Meditate", "Read"}
    assert views[0]["value_today"] is None and views[0]["met_today"] is False
    assert views[0]["streak"] == 0 and views[0]["week"] == [0, 7]


def test_numeric_target_must_be_positive_for_good(client):
    assert _mk(client, kind="numeric", target=0).status_code == 422
    assert _mk(client, kind="numeric", target=0, polarity="bad").status_code == 200  # a limit of 0 is allowed


def test_create_bad_numeric_without_target(client):
    r = _mk(client, name="Push-ups", kind="numeric", unit="reps", polarity="bad")
    assert r.status_code == 200
    v = r.json()
    assert v["polarity"] == "bad" and v["target"] is None and v["has_goal"] is False and v["streak"] is None


def test_good_numeric_without_target_is_tracking_only(client):
    v = _mk(client, name="Push-ups", kind="numeric", unit="reps").json()
    assert v["has_goal"] is False and v["streak"] is None and v["color"] is None and v["polarity"] == "good"


def test_bad_weekly_allows_zero(client):
    assert _mk(client, frequency="weekly", per_week=0, polarity="bad").status_code == 200
    assert _mk(client, frequency="weekly", per_week=7, polarity="bad").status_code == 422
    assert _mk(client, frequency="weekly", per_week=0).status_code == 422


def test_unknown_color_rejected(client):
    assert _mk(client, color="neon").status_code == 422
    assert _mk(client, color="teal").json()["color"] == "teal"


def test_patch_clears_target(client):
    h = _mk(client, name="Read", kind="numeric", target=30, unit="pages").json()
    r = client.patch(f"/api/habits/{h['id']}", json={"target": None})
    assert r.status_code == 200
    assert r.json()["target"] is None and r.json()["has_goal"] is False


def test_patch_polarity_keeps_checkins(client):
    h = _mk(client).json()
    client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 1})
    client.patch(f"/api/habits/{h['id']}", json={"polarity": "bad", "color": "amber"})
    v = next(x for x in client.get(f"/api/habits?date={D}").json() if x["id"] == h["id"])
    assert v["polarity"] == "bad" and v["color"] == "amber"
    assert v["value_today"] == 1 and v["met_today"] is False and v["streak"] == 0


def test_view_total_7d(client):
    h = _mk(client, name="Push-ups", kind="numeric", unit="reps").json()
    client.put(f"/api/checkins/{h['id']}/2026-12-02", json={"value": 4})  # outside the 7 days
    client.put(f"/api/checkins/{h['id']}/2026-12-05", json={"value": 2})
    v = client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 3}).json()
    assert v["total_7d"] == 5


def test_weekly_without_per_week_422(client):
    assert _mk(client, frequency="weekly").status_code == 422
    assert _mk(client, frequency="weekly", per_week=8).status_code == 422
    assert _mk(client, frequency="weekly", per_week=3).status_code == 200


def test_checkin_updates_streak_and_week(client):
    h = _mk(client, name="Read", kind="numeric", target=30, unit="pages").json()
    client.put(f"/api/checkins/{h['id']}/2026-12-08", json={"value": 30})
    v = client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 31}).json()
    assert v["value_today"] == 31 and v["met_today"] is True and v["streak"] == 2 and v["week"] == [2, 7]
    v = client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 20}).json()
    assert v["met_today"] is False and v["streak"] == 1


def test_uncheck_sets_zero_and_breaks(client):
    h = _mk(client).json()
    client.put(f"/api/checkins/{h['id']}/2026-12-08", json={"value": 1})
    client.put(f"/api/checkins/{h['id']}/2026-12-07", json={"value": 1})
    client.put(f"/api/checkins/{h['id']}/2026-12-08", json={"value": 0})
    assert client.get(f"/api/habits?date={D}").json()[0]["streak"] == 0
    rows = client.get("/api/checkins?start=2026-12-08&end=2026-12-08").json()
    assert rows == [{"habit_id": h["id"], "date": "2026-12-08", "value": 0}]


def test_checkin_before_start_moves_start_back(client):
    h = _mk(client, start_date=D).json()
    client.put(f"/api/checkins/{h['id']}/2026-12-08", json={"value": 1})
    v = client.put(f"/api/checkins/{h['id']}/{D}", json={"value": 1}).json()
    assert v["start_date"] == "2026-12-08" and v["streak"] == 2


def test_checkin_unknown_habit_404(client):
    assert client.put(f"/api/checkins/nope/{D}", json={"value": 1}).status_code == 404


def test_patch_and_archive(client):
    h = _mk(client).json()
    p = client.patch(f"/api/habits/{h['id']}", json={"name": "Sit", "archived": True}).json()
    assert p["name"] == "Sit" and p["archived"] is True
    assert client.patch(f"/api/habits/{h['id']}", json={"kind": "numeric"}).status_code == 422


def test_archived_hidden_by_default(client):
    h = _mk(client).json()
    client.patch(f"/api/habits/{h['id']}", json={"archived": True})
    assert client.get(f"/api/habits?date={D}").json() == []
    assert len(client.get(f"/api/habits?date={D}&include_archived=true").json()) == 1


def test_archived_habit_checkins_in_history(client):
    h = _mk(client).json()
    client.put(f"/api/checkins/{h['id']}/2026-12-08", json={"value": 1})
    client.patch(f"/api/habits/{h['id']}", json={"archived": True})
    grid = client.get(f"/api/habits/{h['id']}/grid?start=2026-12-08&end=2026-12-08").json()
    assert grid == [{"date": "2026-12-08", "value": 1, "met": True, "before_start": False}]
    assert client.get("/api/checkins?start=2026-12-01&end=2026-12-31").json()[0]["value"] == 1


def test_delete_habit(client):
    h = _mk(client).json()
    assert client.delete(f"/api/habits/{h['id']}").status_code == 204
    assert client.get(f"/api/habits?date={D}&include_archived=true").json() == []


def test_patch_works_with_unknown_synced_color(client, app_conn=None):
    h = _mk(client).json()
    from app.core import store
    with client.app.state.db.connect() as conn:  # a color from a newer version, as sync would store it
        row = store.get(conn, "habits", h["id"])
        store.upsert(conn, "habits", h["id"], {k: row[k] for k in ("name", "kind", "unit", "target", "frequency",
                     "per_week", "start_date", "archived", "sort", "polarity")} | {"color": "neon"})
    r = client.patch(f"/api/habits/{h['id']}", json={"archived": True})
    assert r.status_code == 200
    assert r.json()["archived"] is True and r.json()["color"] == "neon"  # kept as-is; the UI shows the default
