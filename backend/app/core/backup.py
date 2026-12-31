"""Validation for JSON backups: every restored row must be one the API itself would accept."""

from __future__ import annotations

from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field, ValidationError, model_validator

from app.api.common import DateStr
from app.api.habits import HabitIn
from app.api.prompts import PromptIn
from app.api.quotes import QuoteIn
from app.api.reviews import ReviewPromptRow
from app.api.thoughts import ThoughtIn
from app.api.worksheets import WorksheetIn
from app.core.content import Content
from app.core.review import is_monday


class _Row(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: str = Field(min_length=1)
    created_at: str = Field(min_length=1)
    updated_at: str | None = None
    device: str | None = None


class EntryRow(_Row):
    date: DateStr
    slot: Literal["morning", "evening"]
    mood: int | None = Field(default=None, ge=1, le=10)
    prompt_id: str | None = None
    prompt_text: str | None = None
    fields: dict[str, str] = Field(default_factory=dict)

    @model_validator(mode="after")
    def _id(self):
        if self.id != f"{self.date}_{self.slot}":
            raise ValueError(f"entry id must be '{self.date}_{self.slot}'")
        return self


class HabitRow(_Row, HabitIn):
    archived: bool = False


class CheckinRow(_Row):
    habit_id: str = Field(min_length=1)
    date: DateStr
    value: float = Field(ge=0)

    @model_validator(mode="after")
    def _id(self):
        if self.id != f"{self.habit_id}_{self.date}":
            raise ValueError(f"check-in id must be '{self.habit_id}_{self.date}'")
        return self


class ThoughtRow(_Row, ThoughtIn):
    pass


class PromptRow(_Row, PromptIn):
    active: bool = True


class WorksheetRow(_Row, WorksheetIn):
    pass


class QuoteRow(_Row, QuoteIn):
    active: bool = True


class ReviewRow(_Row):
    week: DateStr
    summary: str = ""
    habit_comment: str = ""
    summarized_at: str | None = None
    prompts: list[ReviewPromptRow] = Field(default_factory=list)

    @model_validator(mode="after")
    def _id(self):
        if self.id != self.week or not is_monday(self.week):
            raise ValueError("a weekly review's id must be its week's Monday")
        return self


MODELS: dict[str, type[_Row]] = {
    "entries": EntryRow, "habits": HabitRow, "checkins": CheckinRow,
    "thought_records": ThoughtRow, "prompts": PromptRow, "worksheets": WorksheetRow,
    "quotes": QuoteRow, "weekly_reviews": ReviewRow,
}


def validate_row(table: str, row: Any, content: Content) -> dict:
    """Return the row as storable values, or raise ValueError naming the problem."""
    try:
        m = MODELS[table].model_validate(row)
    except ValidationError as e:
        raise ValueError(f"{table} row {row.get('id') if isinstance(row, dict) else row!r}: {e.errors()[0]['msg']}") from None
    if isinstance(m, ThoughtRow):
        unknown = [d for d in m.distortions if d not in content.distortion_ids]
        if unknown:
            raise ValueError(f"thought_records row {m.id}: unknown thinking traps {unknown}")
    if isinstance(m, WorksheetRow):
        template = content.worksheet(m.template_id)
        if template:  # a worksheet from a newer version is restored as it is
            template.check(m.answers)
    out = m.model_dump(exclude={"updated_at", "device"})
    for k in ("archived", "active"):
        if k in out:
            out[k] = int(out[k])
    return out
