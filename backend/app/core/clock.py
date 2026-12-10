"""Single source of 'now' so tests can monkeypatch it."""

from __future__ import annotations

from datetime import datetime, timezone


def now_iso() -> str:
    """ISO-8601 UTC with milliseconds, e.g. 2026-12-09T07:15:02.123Z."""
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")
