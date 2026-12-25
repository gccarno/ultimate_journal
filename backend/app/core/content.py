"""Built-in content shipped with the app: CBT prompts, thinking traps and worksheet templates."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Annotated, Any, Literal

from pydantic import BaseModel, Field, ValidationError, model_validator

Slot = Literal["morning", "evening"]


class Prompt(BaseModel):
    id: str
    text: str
    slot: Slot
    technique: str
    builtin: bool = True


class Distortion(BaseModel):
    id: str
    name: str
    description: str
    example: str


class TextField(BaseModel):
    id: str
    kind: Literal["text"]
    label: str
    hint: str = ""

    def check(self, value: Any) -> None:
        if not isinstance(value, str):
            raise ValueError(f"{self.id} must be text")


class SplitField(BaseModel):
    """100 points shared by two sides. The answer is the left side's points."""
    id: str
    kind: Literal["split"]
    label: str
    hint: str = ""
    left: str
    right: str

    def check(self, value: Any) -> None:
        if type(value) is not int or not 0 <= value <= 100:
            raise ValueError(f"{self.id} must be a whole number from 0 to 100")


class WorksheetTemplate(BaseModel):
    """Saved answers are keyed by field id, so a published field id is never renamed or reused."""
    id: str
    name: str
    when: str
    title_field: str
    fields: list[Annotated[TextField | SplitField, Field(discriminator="kind")]]

    @model_validator(mode="after")
    def _fields(self):
        _unique([f.id for f in self.fields], f"{self.id} field")
        if not any(f.id == self.title_field and f.kind == "text" for f in self.fields):
            raise ValueError(f"{self.id}: title_field must name a text field")
        return self

    def check(self, answers: dict[str, Any]) -> None:
        """Raise ValueError if a known answer has the wrong type. None means not answered."""
        for f in self.fields:
            if answers.get(f.id) is not None:
                f.check(answers[f.id])


class Content(BaseModel):
    prompts: list[Prompt]
    distortions: list[Distortion]
    worksheets: list[WorksheetTemplate]

    def worksheet(self, id: str) -> WorksheetTemplate | None:
        return next((w for w in self.worksheets if w.id == id), None)

    @property
    def distortion_ids(self) -> list[str]:
        return [d.id for d in self.distortions]


def _unique(ids: list[str], what: str) -> None:
    seen: set[str] = set()
    for i in ids:
        if i in seen:
            raise ValueError(f"duplicate {what} id: {i}")
        seen.add(i)


def load_content(directory: Path) -> Content:
    directory = Path(directory)
    try:
        prompts = [Prompt(**p, builtin=True) for p in json.loads((directory / "prompts.json").read_text("utf-8"))]
        distortions = [Distortion(**d) for d in json.loads((directory / "distortions.json").read_text("utf-8"))]
        worksheets = [WorksheetTemplate(**w) for w in json.loads((directory / "worksheets.json").read_text("utf-8"))]
    except ValidationError as e:
        raise ValueError(str(e)) from e
    _unique([p.id for p in prompts], "prompt")
    _unique([d.id for d in distortions], "distortion")
    _unique([w.id for w in worksheets], "worksheet")
    return Content(prompts=prompts, distortions=distortions, worksheets=worksheets)
