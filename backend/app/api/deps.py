from __future__ import annotations

import sqlite3
from collections.abc import Iterator

from fastapi import Depends, Request


def get_conn(request: Request) -> Iterator[sqlite3.Connection]:
    with request.app.state.db.connect() as conn:
        yield conn


# scope="function": commit (the code after `yield`) runs before the response is sent, so a failed
# commit becomes a 500 instead of a 200 the client takes as "Saved".
DB = Depends(get_conn, scope="function")
