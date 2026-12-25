import threading
from concurrent.futures import ThreadPoolExecutor

import pytest
from fastapi.testclient import TestClient

from app.cloud import mapping, sync
from app.core.claude import ClaudeError
from app.core.db import Database
from app.main import create_app

W, SUN = "2026-12-14", "2026-12-20"
URL = f"/api/reviews/{W}"
REPLY = {"summary": "A steady week.", "habit_comment": "Running is getting better.",
         "prompts": [{"text": "What helped on Thursday?", "reason": "Mood rose."},
                     {"text": "What next?", "reason": "Looking ahead."}]}


@pytest.fixture
def asked(app):
    """Stands in for Claude. `asked.reply` is returned, raised or called; `asked.text` is what it was sent."""
    class Fake:
        reply: object = REPLY
        text = instructions = None

        def __call__(self, instructions, text, schema):
            self.instructions, self.text = instructions, text
            if isinstance(self.reply, Exception):
                raise self.reply
            return self.reply() if callable(self.reply) else self.reply
    app.state.ask_claude = Fake()
    return app.state.ask_claude


def seed(client):
    for d, text in ((W, "Finish the slides"), ("2026-12-10", "Older private note")):
        client.put(f"/api/entries/{d}/morning", json={
            "mood": 4, "prompt_id": "x", "prompt_text": "Q?", "fields": {"intention": text}})
    client.post("/api/worksheets", json={"template_id": "weigh_it_up", "date": "2026-12-16",
                                         "answers": {"subject": "I must be perfect"}})
    h = client.post("/api/habits", json={"name": "Run", "kind": "boolean", "frequency": "weekly", "per_week": 3,
                                         "start_date": "2026-11-01"}).json()
    client.put(f"/api/checkins/{h['id']}/2026-12-15", json={"value": 1})


def get(client, today=SUN):
    return client.get(URL, params={"today": today}).json()


def summarize(client, today=SUN):
    return client.post(f"{URL}/summary", json={"today": today})


def put(client, id, answer, text="What helped on Thursday?"):
    return client.put(f"{URL}/answers/{id}", json={"text": text, "reason": "r", "answer": answer})


def answers(client):
    return {p["text"]: p["answer"] for p in get(client)["prompts"] if p["answer"]}


def test_before_a_summary(client):
    seed(client)
    r = get(client)
    assert (r["week"], r["end"], r["finished"], r["has_entries"]) == (W, SUN, True, True)
    assert r["summary"] == "" and r["summarized_at"] is None
    assert len(r["prompts"]) == 6 and all(p["answer"] == "" for p in r["prompts"])
    [h] = r["habits"]
    assert h["name"] == "Run" and h["weeks"][-1] == {"week": W, "value": 1, "of": 3} and h["trend"] == "better"


def test_archived_habits_are_left_out(client):
    seed(client)
    id = get(client)["habits"][0]["habit_id"]
    client.patch(f"/api/habits/{id}", json={"archived": True})
    assert get(client)["habits"] == []


def test_habits_begun_after_the_week_are_left_out(client):
    client.post("/api/habits", json={"name": "New", "kind": "boolean", "frequency": "daily", "start_date": "2026-12-21"})
    assert get(client, today="2026-12-25")["habits"] == []


def test_summary_is_saved_and_sent_only_that_week(client, asked):
    seed(client)
    r = summarize(client).json()
    assert r["summary"] == "A steady week." and r["habit_comment"] and r["summarized_at"]
    assert [p["text"] for p in r["prompts"]] == ["What helped on Thursday?", "What next?"]
    assert get(client) == r
    assert "Finish the slides" in asked.text and "I must be perfect" in asked.text
    assert "- Run (good habit), goals met each week: 0/3" in asked.text and "getting better" in asked.text
    assert "Older private note" not in asked.text and "isn't over" not in asked.text
    assert asked.instructions.startswith("You help someone look back")


def test_unfinished_week_says_so(client, asked):
    seed(client)
    assert summarize(client, today="2026-12-16").json()["finished"] is False
    assert "The week isn't over: today is 2026-12-16." in asked.text


def test_standard_prompt_answer_survives_a_summary(client, asked):
    seed(client)
    p = get(client)["prompts"][2]
    assert put(client, p["id"], "Mostly work", p["text"]).status_code == 204
    before = get(client)["prompts"]
    assert len(before) == 6 and answers(client) == {p["text"]: "Mostly work"}
    summarize(client)
    assert [x["text"] for x in get(client)["prompts"]] == [p["text"], "What helped on Thursday?", "What next?"]
    assert answers(client) == {p["text"]: "Mostly work"}


def test_new_summary_keeps_answered_prompts_only(client, asked):
    seed(client)
    first = summarize(client).json()["prompts"]
    put(client, first[0]["id"], "The run")
    asked.reply = {**REPLY, "prompts": [{"text": "New?", "reason": ""}]}
    assert [p["text"] for p in summarize(client).json()["prompts"]] == ["What helped on Thursday?", "New?"]
    assert answers(client) == {"What helped on Thursday?": "The run"}


def test_answer_saved_during_a_summary_is_kept(client, asked):
    seed(client)
    first = summarize(client).json()["prompts"][0]

    def reply():
        assert put(client, first["id"], "Written meanwhile").status_code == 204
        return REPLY
    asked.reply = reply
    summarize(client)
    assert answers(client) == {"What helped on Thursday?": "Written meanwhile"}


def test_answer_to_a_prompt_that_was_just_replaced_is_kept(client, asked):
    seed(client)
    old = summarize(client).json()["prompts"][0]
    asked.reply = {**REPLY, "prompts": [{"text": "New?", "reason": ""}]}
    summarize(client)
    put(client, old["id"], "Finished typing late")
    assert answers(client) == {"What helped on Thursday?": "Finished typing late"}


def test_answers_saved_together_are_all_kept(client):
    with ThreadPoolExecutor(8) as pool:
        codes = list(pool.map(lambda i: put(client, f"p{i}", f"a{i}", f"q{i}").status_code, range(16)))
    assert codes == [204] * 16
    assert answers(client) == {f"q{i}": f"a{i}" for i in range(16)}


@pytest.mark.parametrize("reply", [ClaudeError("limit"), {"summary": "x"}, {**REPLY, "summary": ""}, {**REPLY, "prompts": []}])
def test_failure_changes_nothing(client, asked, reply):
    seed(client)
    before = summarize(client).json()
    asked.reply = reply
    r = summarize(client)
    assert r.status_code == 503 and "Claude" in r.json()["detail"]
    assert get(client) == before
    asked.reply = REPLY
    assert summarize(client).status_code == 200  # the lock was released


def test_one_summary_at_a_time(client, asked):
    seed(client)
    started, release = threading.Event(), threading.Event()

    def reply():
        started.set()
        release.wait(5)
        return REPLY
    asked.reply = reply
    with ThreadPoolExecutor(1) as pool:
        first = pool.submit(summarize, client)
        assert started.wait(5)
        assert summarize(client).status_code == 409
        release.set()
        assert first.result().status_code == 200


def test_bad_weeks_422(client, asked):
    assert client.get("/api/reviews/2026-12-15", params={"today": SUN}).status_code == 422
    assert client.get(URL, params={"today": "2026-12-13"}).status_code == 422
    assert client.post(f"{URL}/summary", json={"today": "2026-12-13"}).status_code == 422
    assert client.put("/api/reviews/2026-12-15/answers/p", json={"text": "q", "answer": "a"}).status_code == 422


def test_empty_week_is_never_sent(client, asked):
    assert get(client)["has_entries"] is False
    assert summarize(client).status_code == 422 and asked.text is None


def test_backup_round_trip(client, asked, tmp_path):
    seed(client)
    put(client, summarize(client).json()["prompts"][0]["id"], "The run")
    dump = client.get("/api/export/json").json()
    assert len(dump["weekly_reviews"]) == 1
    with TestClient(create_app(db_path=tmp_path / "o.db", static_dir=tmp_path / "none")) as other:
        assert other.post("/api/import/json", json=dump).json()["imported"]["weekly_reviews"] == 1
        assert get(other) == get(client)
        del dump["weekly_reviews"]  # a backup from before reviews existed
        assert other.post("/api/import/json", json=dump).status_code == 200
        bad = {"id": "2026-12-15", "week": "2026-12-15", "created_at": "t"}
        assert other.post("/api/import/json", json={"version": 1, "weekly_reviews": [bad]}).status_code == 422


def test_reviews_never_sync():
    assert "weekly_reviews" not in sync.ORDER
    assert "weekly_reviews" not in mapping.COLUMNS


def test_upgrade_from_v4_keeps_rows(tmp_path):
    db = Database(tmp_path / "v4.db")
    db.init()
    with db.connect() as conn:
        conn.executescript("DROP TABLE weekly_reviews; PRAGMA user_version = 4;")
        conn.execute("INSERT INTO worksheets (id, created_at, updated_at, date, template_id) "
                     "VALUES ('w', 't', 't', '2026-12-14', 'weigh_it_up')")
    db.init()
    with db.connect() as conn:
        assert conn.execute("SELECT COUNT(*) FROM weekly_reviews").fetchone()[0] == 0
        assert conn.execute("SELECT id FROM worksheets").fetchone()[0] == "w"
        assert conn.execute("PRAGMA user_version").fetchone()[0] == 5
