"""SQLite storage. Every table carries the sync fields used in Phase 2:
id, created_at, updated_at, deleted (soft delete), dirty (needs push), device."""

from __future__ import annotations

import sqlite3
from collections.abc import Iterator
from contextlib import contextmanager
from pathlib import Path

_COMMON = """
    id TEXT PRIMARY KEY,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    dirty INTEGER NOT NULL DEFAULT 1,
    device TEXT NOT NULL DEFAULT 'web'"""

SCHEMA = f"""
CREATE TABLE IF NOT EXISTS entries ({_COMMON},
    date TEXT NOT NULL,
    slot TEXT NOT NULL CHECK (slot IN ('morning', 'evening')),
    mood INTEGER,
    prompt_id TEXT,
    prompt_text TEXT,
    fields TEXT NOT NULL DEFAULT '{{}}'          -- JSON object
);
CREATE INDEX IF NOT EXISTS entries_date ON entries(date);

CREATE TABLE IF NOT EXISTS habits ({_COMMON},
    name TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('boolean', 'numeric')),
    unit TEXT,
    target REAL,
    frequency TEXT NOT NULL CHECK (frequency IN ('daily', 'weekly')),
    per_week INTEGER,
    start_date TEXT NOT NULL,                -- local YYYY-MM-DD the habit counts from
    archived INTEGER NOT NULL DEFAULT 0,
    sort INTEGER NOT NULL DEFAULT 0,
    polarity TEXT NOT NULL DEFAULT 'good' CHECK (polarity IN ('good', 'bad')),  -- v3
    color TEXT                               -- v3: swatch name; NULL = polarity default
);

CREATE TABLE IF NOT EXISTS checkins ({_COMMON},
    habit_id TEXT NOT NULL,
    date TEXT NOT NULL,
    value REAL NOT NULL
);
CREATE INDEX IF NOT EXISTS checkins_habit_date ON checkins(habit_id, date);

CREATE TABLE IF NOT EXISTS thought_records ({_COMMON},
    entry_id TEXT,
    date TEXT NOT NULL,
    situation TEXT NOT NULL DEFAULT '',
    automatic_thought TEXT NOT NULL,
    emotions TEXT NOT NULL DEFAULT '[]',         -- JSON [{{name, before, after}}]
    distortions TEXT NOT NULL DEFAULT '[]',      -- JSON array of ids
    evidence_for TEXT NOT NULL DEFAULT '',
    evidence_against TEXT NOT NULL DEFAULT '',
    balanced_thought TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS thought_records_date ON thought_records(date);

CREATE TABLE IF NOT EXISTS prompts ({_COMMON},
    text TEXT NOT NULL,
    slot TEXT NOT NULL CHECK (slot IN ('morning', 'evening')),
    technique TEXT NOT NULL,
    active INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS worksheets ({_COMMON},  -- v4
    entry_id TEXT,
    date TEXT NOT NULL,
    template_id TEXT NOT NULL,                   -- may be a template this version doesn't know
    answers TEXT NOT NULL DEFAULT '{{}}'         -- JSON object keyed by template field id
);
CREATE INDEX IF NOT EXISTS worksheets_date ON worksheets(date);

CREATE TABLE IF NOT EXISTS quotes ({_COMMON},  -- v6: the user's own
    text TEXT NOT NULL,
    author TEXT NOT NULL DEFAULT '',
    slot TEXT NOT NULL CHECK (slot IN ('morning', 'evening', 'both')),
    active INTEGER NOT NULL DEFAULT 1,
    start_date TEXT NOT NULL                     -- local YYYY-MM-DD it was added
);
"""

# v2: sync bookkeeping. Kept apart from SCHEMA, which is the synced tables.
SYNC_SCHEMA = """
CREATE TABLE IF NOT EXISTS sync_meta (key TEXT PRIMARY KEY, value TEXT);
CREATE TABLE IF NOT EXISTS cloud_account (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    uid TEXT NOT NULL,
    email TEXT,
    refresh_token TEXT NOT NULL,
    connected_at TEXT NOT NULL
);
"""

# v5: tables that stay on this computer. They carry the sync columns so they could sync later, but no sync code names them.
LOCAL_SCHEMA = f"""
CREATE TABLE IF NOT EXISTS weekly_reviews ({_COMMON},
    week TEXT NOT NULL,                          -- the week's Monday; also the id
    summary TEXT NOT NULL DEFAULT '',
    habit_comment TEXT NOT NULL DEFAULT '',
    summarized_at TEXT,
    prompts TEXT NOT NULL DEFAULT '[]'           -- JSON [{{id, text, reason, answer}}]
);
"""

# v3: habits.polarity and habits.color, added to older files by `_add_columns`.
V3_COLUMNS = {
    "polarity": "TEXT NOT NULL DEFAULT 'good' CHECK (polarity IN ('good', 'bad'))",
    "color": "TEXT",
}

SCHEMA_VERSION = 6


class Database:
    def __init__(self, path: Path | str):
        self.path = Path(path)

    @contextmanager
    def connect(self) -> Iterator[sqlite3.Connection]:
        # FastAPI may open the connection (sync dependency) and use it (sync endpoint) on different
        # threadpool threads. Each request owns its connection and uses it sequentially, so this is safe.
        conn = sqlite3.connect(self.path, check_same_thread=False, timeout=10)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA foreign_keys = ON")
        try:
            yield conn
            conn.commit()
        except BaseException:
            conn.rollback()
            raise
        finally:
            conn.close()

    def init(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.connect() as conn:
            conn.execute("PRAGMA journal_mode = WAL")  # readers don't block the writer
            conn.executescript(SCHEMA + SYNC_SCHEMA + LOCAL_SCHEMA)
            have = {r[1] for r in conn.execute("PRAGMA table_info(habits)")}
            for col, ddl in V3_COLUMNS.items():
                if col not in have:
                    conn.execute(f"ALTER TABLE habits ADD COLUMN {col} {ddl}")
            conn.execute(f"PRAGMA user_version = {SCHEMA_VERSION}")
