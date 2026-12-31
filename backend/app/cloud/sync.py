"""Two-way sync between the local SQLite DB and users/{uid}/ in Firestore (contract: docs/sync.md).

Every synced row is a document with the same id. The copy with the later `updatedAt` wins; on a
tie the local copy stays. Deletes are `deleted: true` markers, never removals.

Push: dirty rows are written conditionally (`exists=false`, or the `updateTime` of the doc we
compared against), so a phone write that lands in between fails the precondition instead of
being overwritten; the row stays dirty and the next sync settles it. `dirty` is cleared only
where `updated_at` still equals what was pushed, so an edit made during the sync goes up next time.

Pull: per collection, docs whose server-set `syncedAt` is after the stored cursor.

Network calls happen outside DB transactions so the app stays responsive during a sync.
"""

from __future__ import annotations

import logging
import sqlite3
from dataclasses import asdict, dataclass, field

from app.cloud.firestore import OK, Firestore, decode_fields
from app.cloud.mapping import COLLECTIONS, COLUMNS, from_doc, to_doc
from app.core.db import Database

log = logging.getLogger(__name__)

# Parents before children, so a pulled check-in usually finds its habit already there.
ORDER = ["habits", "prompts", "entries", "checkins", "thought_records", "worksheets", "quotes"]
CURSOR = "cursor."


@dataclass
class SyncReport:
    pushed: dict[str, int] = field(default_factory=dict)
    pulled: dict[str, int] = field(default_factory=dict)

    def as_dict(self) -> dict:
        return asdict(self)


def get_meta(db: Database, key: str) -> str | None:
    with db.connect() as conn:
        row = conn.execute("SELECT value FROM sync_meta WHERE key = ?", (key,)).fetchone()
    return row["value"] if row else None


def set_meta(db: Database, key: str, value: str | None) -> None:
    with db.connect() as conn:
        conn.execute("INSERT INTO sync_meta (key, value) VALUES (?, ?) "
                     "ON CONFLICT(key) DO UPDATE SET value = excluded.value", (key, value))


def forget_sync_state(conn: sqlite3.Connection) -> None:
    """Treat everything as never synced, e.g. before syncing with a different account."""
    conn.execute("DELETE FROM sync_meta WHERE key LIKE ?", (CURSOR + "%",))
    for table in ORDER:
        conn.execute(f"UPDATE {table} SET dirty = 1")


def _apply(conn: sqlite3.Connection, table: str, row: dict) -> bool:
    """Write a remote row unless the local copy is as new or newer. Atomic: the comparison
    happens in the same statement, so a local edit can't slip in between."""
    cols = list(row)
    sql = (f"INSERT INTO {table} ({', '.join(cols)}, dirty) VALUES ({', '.join('?' * len(cols))}, 0) "
           f"ON CONFLICT(id) DO UPDATE SET {', '.join(f'{c} = excluded.{c}' for c in cols)}, dirty = 0 "
           f"WHERE excluded.updated_at > {table}.updated_at")
    return conn.execute(sql, list(row.values())).rowcount > 0


def _parse(table: str, doc: dict) -> dict | None:
    try:
        return from_doc(table, decode_fields(doc.get("fields", {})))
    except (ValueError, TypeError) as e:
        log.warning("skipping malformed %s doc %s: %s", table, doc.get("name", "?").rsplit("/", 1)[-1], e)
        return None


def _push(db: Database, fs: Firestore, uid: str, table: str) -> int:
    coll = COLLECTIONS[table]
    cols = ", ".join(COLUMNS[table])
    with db.connect() as conn:
        rows = [dict(r) for r in conn.execute(f"SELECT {cols} FROM {table} WHERE dirty = 1")]
    if not rows:
        return 0
    names = [fs.name(f"users/{uid}/{coll}/{r['id']}") for r in rows]
    docs = fs.batch_get(names)

    writes, pending, settled = [], [], []
    applied: list[dict] = []
    for name, r in zip(names, rows):
        doc = docs.get(name)
        if doc is None:
            writes.append(Firestore.set(name, to_doc(table, r), server_time="syncedAt", exists=False))
            pending.append(r)
            continue
        remote = _parse(table, doc)
        if remote is None or remote["updated_at"] < r["updated_at"]:
            writes.append(Firestore.set(name, to_doc(table, r), server_time="syncedAt",
                                        update_time=doc["updateTime"]))
            pending.append(r)
        elif remote["updated_at"] > r["updated_at"]:
            applied.append(remote)
        else:
            settled.append(r)  # same version on both sides

    codes = fs.batch_write(writes) if writes else []
    landed = [r for r, code in zip(pending, codes) if code == OK]
    with db.connect() as conn:
        for remote in applied:
            _apply(conn, table, remote)
        conn.executemany(f"UPDATE {table} SET dirty = 0 WHERE id = ? AND updated_at = ?",
                         [(r["id"], r["updated_at"]) for r in landed + settled])
    failed = len(pending) - len(landed)
    if failed:
        log.info("%s: %d write(s) rejected; they stay dirty for the next sync", table, failed)
    return len(landed)


def _pull(db: Database, fs: Firestore, uid: str, table: str) -> int:
    coll = COLLECTIONS[table]
    key = CURSOR + coll
    docs = fs.query_since(f"users/{uid}", coll, "syncedAt", get_meta(db, key))
    if not docs:
        return 0
    count = 0
    with db.connect() as conn:
        for doc in docs:
            remote = _parse(table, doc)
            if remote is not None and _apply(conn, table, remote):
                count += 1
        last = docs[-1]["fields"]["syncedAt"]["timestampValue"]
        conn.execute("INSERT INTO sync_meta (key, value) VALUES (?, ?) "
                     "ON CONFLICT(key) DO UPDATE SET value = excluded.value", (key, last))
    return count


def sync_once(db: Database, fs: Firestore, uid: str) -> SyncReport:
    report = SyncReport()
    for table in ORDER:
        report.pushed[table] = _push(db, fs, uid, table)
    for table in ORDER:
        report.pulled[table] = _pull(db, fs, uid, table)
    return report
