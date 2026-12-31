"""Pure mapping between local sqlite rows and Firestore docs (see docs/sync.md).

Local columns are snake_case; doc fields are camelCase. Booleans are 0/1 locally, `distortions`
is a JSON string locally and an array in the cloud, `fields`/`emotions`/`answers` stay JSON strings, and
numbers that may be fractional are always doubles in the cloud so Kotlin reads a Double.
`dirty` never leaves the device and `syncedAt` never enters it."""

from __future__ import annotations

import json
from typing import Any

COLLECTIONS: dict[str, str] = {
    "entries": "entries",
    "habits": "habits",
    "checkins": "checkins",
    "thought_records": "thoughtRecords",
    "prompts": "prompts",
    "worksheets": "worksheets",
    "quotes": "quotes",
}

REQUIRED = object()  # no default: a doc without this field is malformed

_COMMON: dict[str, Any] = {"id": REQUIRED, "created_at": REQUIRED, "updated_at": REQUIRED,
                           "deleted": 0, "device": "web"}

# Column -> default used when a doc lacks the field (mirrors app.core.db.SCHEMA; a test checks it).
COLUMNS: dict[str, dict[str, Any]] = {
    "entries": {**_COMMON, "date": REQUIRED, "slot": REQUIRED, "mood": None, "prompt_id": None,
                "prompt_text": None, "fields": "{}"},
    "habits": {**_COMMON, "name": REQUIRED, "kind": REQUIRED, "unit": None, "target": None,
               "frequency": REQUIRED, "per_week": None, "start_date": REQUIRED, "archived": 0, "sort": 0,
               "polarity": "good", "color": None},
    "checkins": {**_COMMON, "habit_id": REQUIRED, "date": REQUIRED, "value": REQUIRED},
    "thought_records": {**_COMMON, "entry_id": None, "date": REQUIRED, "situation": "",
                        "automatic_thought": REQUIRED, "emotions": "[]", "distortions": "[]",
                        "evidence_for": "", "evidence_against": "", "balanced_thought": ""},
    "prompts": {**_COMMON, "text": REQUIRED, "slot": REQUIRED, "technique": REQUIRED, "active": 1},
    "worksheets": {**_COMMON, "entry_id": None, "date": REQUIRED, "template_id": REQUIRED, "answers": "{}"},
    "quotes": {**_COMMON, "text": REQUIRED, "author": "", "slot": REQUIRED, "active": 1, "start_date": REQUIRED},
}

_BOOLS = {"deleted", "archived", "active"}
_FLOATS = {"target", "value"}
_ARRAYS = {"distortions"}  # JSON string locally, array in the cloud


def camel(col: str) -> str:
    head, *rest = col.split("_")
    return head + "".join(p.capitalize() for p in rest)


def _columns(table: str) -> dict[str, Any]:
    try:
        return COLUMNS[table]
    except KeyError:
        raise ValueError(f"unknown table: {table!r}") from None


def to_doc(table: str, row: dict) -> dict:
    doc: dict[str, Any] = {}
    for col in _columns(table):
        v = row.get(col)
        if v is not None:
            if col in _BOOLS:
                v = bool(v)
            elif col in _FLOATS:
                v = float(v)
            elif col in _ARRAYS:
                v = json.loads(v)
        doc[camel(col)] = v
    return doc


def from_doc(table: str, fields: dict) -> dict:
    row: dict[str, Any] = {}
    for col, default in _columns(table).items():
        key = camel(col)
        v = fields.get(key)
        if v is None:
            if default is REQUIRED:
                raise ValueError(f"{table} doc is missing {key!r}")
            row[col] = default
            continue
        if col in _BOOLS:
            v = int(bool(v))
        elif col in _FLOATS:
            v = float(v)
        elif col in _ARRAYS:
            v = json.dumps(v)
        row[col] = v
    if table == "habits" and row.get("polarity") not in ("good", "bad"):
        row["polarity"] = "good"  # unknown (future/buggy) values must not trip the SQLite CHECK and wedge sync
    return row
