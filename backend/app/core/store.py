"""Generic record store over the journal tables. Every write stamps the sync fields."""

from __future__ import annotations

import json
import re
import sqlite3
from typing import Any

from app.core import clock

TABLES = {"entries", "habits", "checkins", "thought_records", "prompts", "worksheets", "quotes",
          "weekly_reviews"}
JSON_COLUMNS = {"entries": {"fields"}, "thought_records": {"emotions", "distortions"},
                "worksheets": {"answers"}, "weekly_reviews": {"prompts"}}
_SYSTEM = {"id", "created_at", "updated_at", "deleted", "dirty", "device"}
_ORDER_RE = re.compile(r"^[a-z_]+( (ASC|DESC))?(, ?[a-z_]+( (ASC|DESC))?)*$", re.I)


def _check(table: str) -> None:
    if table not in TABLES:
        raise ValueError(f"unknown table: {table!r}")


def _columns(conn: sqlite3.Connection, table: str) -> set[str]:
    return {r[1] for r in conn.execute(f"PRAGMA table_info({table})")}


def _decode(table: str, row: sqlite3.Row | None) -> dict | None:
    if row is None:
        return None
    d = dict(row)
    for col in JSON_COLUMNS.get(table, ()):
        if d.get(col) is not None:
            d[col] = json.loads(d[col])
    return d


def get(conn: sqlite3.Connection, table: str, id: str) -> dict | None:
    _check(table)
    return _decode(table, conn.execute(f"SELECT * FROM {table} WHERE id = ?", (id,)).fetchone())


def upsert(conn: sqlite3.Connection, table: str, id: str, values: dict[str, Any]) -> dict:
    """Insert or update `id`. Always sets updated_at/dirty/device and revives a deleted row."""
    _check(table)
    cols = _columns(conn, table) - _SYSTEM
    unknown = set(values) - cols
    if unknown:
        raise ValueError(f"unknown columns for {table}: {sorted(unknown)}")
    vals = {k: (json.dumps(v) if k in JSON_COLUMNS.get(table, ()) else v) for k, v in values.items()}
    now = clock.now_iso()
    vals.update(updated_at=now, deleted=0, dirty=1, device="web")
    names = list(vals)
    conn.execute(
        f"INSERT INTO {table} (id, created_at, {', '.join(names)}) VALUES (?, ?, {', '.join('?' * len(names))}) "
        f"ON CONFLICT(id) DO UPDATE SET {', '.join(f'{n} = excluded.{n}' for n in names)}",
        (id, now, *vals.values()),
    )
    return get(conn, table, id)


def list_rows(conn: sqlite3.Connection, table: str, where: str = "", params: tuple = (),
              include_deleted: bool = False, order: str = "") -> list[dict]:
    """`where` and `order` are trusted, code-supplied SQL fragments; values go in `params`."""
    _check(table)
    clauses = [f"({where})"] if where else []
    if not include_deleted:
        clauses.append("deleted = 0")
    sql = f"SELECT * FROM {table}"
    if clauses:
        sql += " WHERE " + " AND ".join(clauses)
    if order:
        if not _ORDER_RE.match(order):
            raise ValueError(f"bad order: {order!r}")
        sql += f" ORDER BY {order}"
    return [_decode(table, r) for r in conn.execute(sql, params)]


def soft_delete(conn: sqlite3.Connection, table: str, id: str) -> bool:
    _check(table)
    cur = conn.execute(f"UPDATE {table} SET deleted = 1, dirty = 1, updated_at = ? WHERE id = ?",
                       (clock.now_iso(), id))
    return cur.rowcount > 0


def restore(conn: sqlite3.Connection, table: str, row: dict[str, Any]) -> None:
    """Write a backed-up row as-is (keeping id and created_at); marks it dirty with a fresh updated_at."""
    _check(table)
    row = dict(row)
    id, created_at = row.pop("id"), row.pop("created_at")
    for col in ("updated_at", "deleted", "dirty", "device"):
        row.pop(col, None)
    upsert(conn, table, id, row)
    conn.execute(f"UPDATE {table} SET created_at = ? WHERE id = ?", (created_at, id))
