from app.core.habits import HabitSpec
from app.core.insights import habit_rate


def _entry(client, date, slot, mood):
    client.put(f"/api/entries/{date}/{slot}", json={"mood": mood, "prompt_id": "p", "prompt_text": "q", "fields": {}})


def _ins(client, start, end):
    return client.get(f"/api/insights?start={start}&end={end}").json()


def test_mood_series(client):
    _entry(client, "2026-12-08", "morning", 5)
    _entry(client, "2026-12-08", "evening", 7)
    _entry(client, "2026-12-09", "evening", 8)
    assert _ins(client, "2026-12-01", "2026-12-31")["mood"] == [
        {"date": "2026-12-08", "morning": 5, "evening": 7},
        {"date": "2026-12-09", "morning": None, "evening": 8},
    ]


def test_habit_rates_daily_and_weekly(client):
    d = client.post("/api/habits", json={"name": "Med", "kind": "boolean", "frequency": "daily",
                                         "start_date": "2026-12-03"}).json()
    w = client.post("/api/habits", json={"name": "Gym", "kind": "boolean", "frequency": "weekly", "per_week": 2,
                                         "start_date": "2026-11-01"}).json()
    for day in ("2026-12-03", "2026-12-04", "2026-12-09"):
        client.put(f"/api/checkins/{d['id']}/{day}", json={"value": 1})
    # Gym: week of 11-30: 3 sessions (capped at 2); week of 12-07: 1 session
    for day in ("2026-11-30", "2026-12-01", "2026-12-02", "2026-12-08"):
        client.put(f"/api/checkins/{w['id']}/{day}", json={"value": 1})
    habits = {h["name"]: h for h in _ins(client, "2026-11-30", "2026-12-09")["habits"]}
    extra = {"polarity": "good", "color": None}
    assert habits["Med"] == {"habit_id": d["id"], "name": "Med", "met": 3, "possible": 7, "rate": 3 / 7, **extra}
    assert habits["Gym"] == {"habit_id": w["id"], "name": "Gym", "met": 3, "possible": 4, "rate": 0.75, **extra}


def test_top_distortions_sorted(client):
    for traps in (["mind_reading"], ["catastrophizing", "mind_reading"], ["mind_reading", "labeling"]):
        client.post("/api/thought-records", json={"date": "2026-12-09", "automatic_thought": "x", "distortions": traps})
    got = _ins(client, "2026-12-09", "2026-12-09")["distortions"]
    assert got == [
        {"id": "mind_reading", "name": "Mind reading", "count": 3},
        {"id": "catastrophizing", "name": "Catastrophizing", "count": 1},
        {"id": "labeling", "name": "Labeling", "count": 1},
    ]


def test_emotion_shift_averages(client):
    client.post("/api/thought-records", json={"date": "2026-12-09", "automatic_thought": "x",
                                              "emotions": [{"name": "a", "before": 80, "after": 40},
                                                           {"name": "b", "before": 60, "after": None}]})
    client.post("/api/thought-records", json={"date": "2026-12-09", "automatic_thought": "y",
                                              "emotions": [{"name": "c", "before": 60, "after": 50}]})
    assert _ins(client, "2026-12-09", "2026-12-09")["emotion_shift"] == {"records": 2, "avg_before": 70, "avg_after": 45}


def test_empty_range(client):
    assert _ins(client, "2026-01-01", "2026-01-31") == {
        "mood": [], "habits": [], "habit_totals": [], "distortions": [],
        "emotion_shift": {"records": 0, "avg_before": None, "avg_after": None}}


def test_bad_daily_rate_counts_clean_days():
    spec = HabitSpec("boolean", None, "daily", None, "2026-11-01", "bad")
    vals = {"2026-12-03": 1.0, "2026-12-05": 1.0, "2026-12-06": 0.0}
    assert habit_rate(spec, vals, "2026-12-01", "2026-12-10") == (8, 10)


def test_bad_weekly_rate_counts_clean_weeks():
    spec = HabitSpec("boolean", None, "weekly", 1, "2026-11-01", "bad")
    vals = {"2026-12-01": 1.0, "2026-12-02": 1.0, "2026-12-08": 1.0}
    assert habit_rate(spec, vals, "2026-11-30", "2026-12-13") == (1, 2)


def test_tracking_only_has_no_rate():
    assert habit_rate(HabitSpec("numeric", None, "daily", None, "2026-11-01"), {"2026-12-01": 3.0},
                      "2026-12-01", "2026-12-10") == (0, 0)


def test_tracking_only_goes_to_totals(client):
    h = client.post("/api/habits", json={"name": "Push-ups", "kind": "numeric", "unit": "reps", "frequency": "daily",
                                         "start_date": "2026-11-01", "color": "blue"}).json()
    client.put(f"/api/checkins/{h['id']}/2026-12-02", json={"value": 2.0})
    client.put(f"/api/checkins/{h['id']}/2026-12-09", json={"value": 3.5})
    client.put(f"/api/checkins/{h['id']}/2026-12-20", json={"value": 9.0})  # outside the range
    ins = _ins(client, "2026-12-01", "2026-12-10")
    assert ins["habits"] == []
    assert ins["habit_totals"] == [{"habit_id": h["id"], "name": "Push-ups", "unit": "reps", "color": "blue",
                                    "polarity": "good", "total": 5.5}]
