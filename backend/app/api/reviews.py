"""Week in review: the habit report, Claude's summary, and answers to prompts about the week.

Claude's output and the user's answers are written separately, so neither can overwrite the other."""

from __future__ import annotations

import logging
import sqlite3
import uuid

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import BaseModel, Field, ValidationError

from app.api.common import DatePath, DateQuery, DateStr
from app.api.deps import DB
from app.api.habits import _spec, _values
from app.core import clock, store
from app.core.claude import ClaudeError, skill_text
from app.core.content import Content
from app.core.review import habit_report, is_finished, is_monday, report_text, week_end

log = logging.getLogger(__name__)
router = APIRouter(prefix="/api/reviews", tags=["reviews"])
_DATED = ("entries", "checkins", "thought_records", "worksheets")


class ReviewPromptRow(BaseModel):
    id: str = Field(min_length=1)
    text: str
    reason: str = ""
    answer: str = ""


class SummaryIn(BaseModel):
    today: DateStr


class AnswerIn(BaseModel):
    """Carries the prompt itself: a new summary may have replaced it while the answer was being typed."""
    text: str = Field(min_length=1)
    reason: str = ""
    answer: str


class SuggestedPrompt(BaseModel):
    text: str = Field(min_length=1, description="The question to reflect on")
    reason: str = Field(description="One line on what in the week it comes from")


class ClaudeReview(BaseModel):
    summary: str = Field(min_length=1)
    habit_comment: str = Field(description="Empty if there are no habit figures")
    prompts: list[SuggestedPrompt] = Field(min_length=1, max_length=8, description="Five prompts")


def _check_week(week: str, today: str | None = None) -> None:
    if not is_monday(week):
        raise HTTPException(422, "a week is named by its Monday")
    if today is not None and week > today:
        raise HTTPException(422, "that week hasn't started yet")


def _has_entries(conn: sqlite3.Connection, week: str) -> bool:
    return any(conn.execute(f"SELECT 1 FROM {t} WHERE deleted = 0 AND date BETWEEN ? AND ? LIMIT 1",
                            (week, week_end(week))).fetchone() for t in _DATED)


def _habits(conn: sqlite3.Connection, week: str, today: str) -> list[dict]:
    """The active habits that had begun by the end of that week."""
    begun = store.list_rows(conn, "habits", "archived = 0 AND start_date <= ?", (min(week_end(week), today),),
                            order="sort, name")
    return [{"habit_id": h["id"], "name": h["name"], "polarity": h["polarity"], "color": h["color"], "unit": h["unit"],
             **habit_report(_spec(h), _values(conn, h["id"]), week, today)} for h in begun]


def _prompts(row: dict | None, content: Content) -> list[dict]:
    """Claude's once there is a summary; until then the standard ones, with any answers already given."""
    saved = row["prompts"] if row else []
    if row and row["summary"]:
        return saved
    known = {p["id"] for p in saved}
    standard = [ReviewPromptRow(**p.model_dump()).model_dump() for p in content.review_prompts if p.id not in known]
    return saved + standard


def _view(conn: sqlite3.Connection, content: Content, week: str, today: str) -> dict:
    row = store.get(conn, "weekly_reviews", week)
    return {"week": week, "end": week_end(week), "finished": is_finished(week, today),
            "has_entries": _has_entries(conn, week),
            "summary": row["summary"] if row else "", "habit_comment": row["habit_comment"] if row else "",
            "summarized_at": row["summarized_at"] if row else None,
            "habits": _habits(conn, week, today), "prompts": _prompts(row, content)}


def _change(conn: sqlite3.Connection, week: str, change) -> None:
    """Read, change and write one review with other writers held off."""
    conn.execute("BEGIN IMMEDIATE")
    row = store.get(conn, "weekly_reviews", week) or {
        "summary": "", "habit_comment": "", "summarized_at": None, "prompts": []}
    values = {k: row[k] for k in ("summary", "habit_comment", "summarized_at", "prompts")}
    store.upsert(conn, "weekly_reviews", week, {"week": week, **change(values)})


def _source(conn: sqlite3.Connection, content: Content, week: str, today: str) -> str:
    """What Claude reads: the week's journal, and the app's own habit figures."""
    from app.api.export import markdown  # export -> backup -> this module
    habits = _habits(conn, week, today)
    parts = [markdown(conn, content, week, week_end(week))]
    if habits:
        parts.append(f"# Habit figures by week\n\nOldest week first. The last figure is the week of {week}.\n\n"
                     + report_text(habits))
    if not is_finished(week, today):
        parts.append(f"The week isn't over: today is {today}.")
    return "\n\n".join(parts) + "\n"


@router.get("/{week}")
def get_review(week: DatePath, today: DateQuery, request: Request, conn: sqlite3.Connection = DB) -> dict:
    _check_week(week, today)
    return _view(conn, request.app.state.content, week, today)


@router.post("/{week}/summary")
def summarize(week: DatePath, body: SummaryIn, request: Request) -> dict:
    # Takes no DB dependency: nothing may stay open while Claude is working.
    _check_week(week, body.today)
    state = request.app.state
    if not state.review_lock.acquire(blocking=False):
        raise HTTPException(409, "A summary is already being written. Give it a moment.")
    try:
        with state.db.connect() as conn:
            if not _has_entries(conn, week):
                raise HTTPException(422, "There's nothing written in this week yet.")
            text = _source(conn, state.content, week, body.today)
        try:
            reply = ClaudeReview.model_validate(
                state.ask_claude(skill_text(state.review_skill), text, ClaudeReview.model_json_schema()))
        except ValidationError:
            log.warning("week summary failed: unexpected reply")
            raise HTTPException(503, str(ClaudeError("failed"))) from None
        except ClaudeError as e:
            log.warning("week summary failed: %s", e.kind)
            raise HTTPException(503, str(e)) from None

        fresh = [ReviewPromptRow(id=str(uuid.uuid4()), **p.model_dump()).model_dump() for p in reply.prompts]
        with state.db.connect() as conn:
            _change(conn, week, lambda old: {
                "summary": reply.summary, "habit_comment": reply.habit_comment, "summarized_at": clock.now_iso(),
                "prompts": [p for p in old["prompts"] if p["answer"].strip()] + fresh})
            return _view(conn, state.content, week, body.today)
    finally:
        state.review_lock.release()


@router.put("/{week}/answers/{prompt_id}", status_code=204)
def answer(week: DatePath, prompt_id: str, body: AnswerIn, conn: sqlite3.Connection = DB) -> Response:
    _check_week(week)

    def change(old: dict) -> dict:
        prompts = old["prompts"]
        mine = next((p for p in prompts if p["id"] == prompt_id), None)
        if mine:
            mine["answer"] = body.answer
        else:
            prompts.append({"id": prompt_id, **body.model_dump()})
        return old
    _change(conn, week, change)
    return Response(status_code=204)
