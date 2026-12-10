"""Prompt rotation. Pure and deterministic so the Android app (Phase 3) picks the same prompt.

Never-used prompts come first, then the least recently used; ties are broken by
sha256(f"{date}|{prompt_id}") so the order varies by day but is identical everywhere."""

from __future__ import annotations

import hashlib

from app.core.content import Prompt


def _tie(date: str, prompt_id: str) -> str:
    return hashlib.sha256(f"{date}|{prompt_id}".encode()).hexdigest()


def pick_prompt(candidates: list[Prompt], last_used: dict[str, str], date: str) -> Prompt | None:
    if not candidates:
        return None
    return min(candidates, key=lambda p: (last_used.get(p.id, ""), _tie(date, p.id)))
