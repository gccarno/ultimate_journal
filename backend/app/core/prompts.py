"""Prompt candidates (built-in + custom) and usage history for rotation."""

from __future__ import annotations

import sqlite3

from app.core import store
from app.core.content import Content, Prompt


def custom_prompts(conn: sqlite3.Connection, slot: str | None = None, active_only: bool = False) -> list[dict]:
    where, params = [], []
    if slot:
        where.append("slot = ?")
        params.append(slot)
    if active_only:
        where.append("active = 1")
    return store.list_rows(conn, "prompts", " AND ".join(where), tuple(params), order="created_at")


def candidates(conn: sqlite3.Connection, content: Content, slot: str) -> list[Prompt]:
    builtin = [p for p in content.prompts if p.slot == slot]
    custom = [Prompt(id=r["id"], text=r["text"], slot=r["slot"], technique=r["technique"], builtin=False)
              for r in custom_prompts(conn, slot, active_only=True)]
    return builtin + custom


def last_used(conn: sqlite3.Connection, slot: str) -> dict[str, str]:
    rows = conn.execute(
        "SELECT prompt_id, MAX(date) FROM entries WHERE slot = ? AND deleted = 0 AND prompt_id IS NOT NULL "
        "GROUP BY prompt_id", (slot,))
    return {pid: d for pid, d in rows}
