"""Built-in content shipped with the app: CBT prompt library and thinking-trap list."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Literal

from pydantic import BaseModel, ValidationError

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


class Content(BaseModel):
    prompts: list[Prompt]
    distortions: list[Distortion]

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
    except ValidationError as e:
        raise ValueError(str(e)) from e
    _unique([p.id for p in prompts], "prompt")
    _unique([d.id for d in distortions], "distortion")
    return Content(prompts=prompts, distortions=distortions)
