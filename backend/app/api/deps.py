from __future__ import annotations

import sqlite3
from collections.abc import Iterator

from fastapi import Request


def get_conn(request: Request) -> Iterator[sqlite3.Connection]:
    with request.app.state.db.connect() as conn:
        yield conn
