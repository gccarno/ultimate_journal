"""Shared API types and helpers."""

from __future__ import annotations

from datetime import date as _date
from typing import Annotated, Literal

from fastapi import HTTPException, Path, Query
from pydantic import AfterValidator

Slot = Literal["morning", "evening"]
_PRIVATE = {"deleted", "dirty", "device"}


def _valid_date(v: str) -> str:
    try:
        if len(v) != 10:
            raise ValueError
        _date.fromisoformat(v)
    except ValueError:
        raise ValueError("date must be YYYY-MM-DD") from None
    return v


DateStr = Annotated[str, AfterValidator(_valid_date)]
DatePath = Annotated[str, Path(pattern=r"^\d{4}-\d{2}-\d{2}$"), AfterValidator(_valid_date)]
DateQuery = Annotated[str, Query(pattern=r"^\d{4}-\d{2}-\d{2}$"), AfterValidator(_valid_date)]


def public(row: dict | None) -> dict | None:
    """Drop the sync bookkeeping columns from an API response."""
    return None if row is None else {k: v for k, v in row.items() if k not in _PRIVATE}


def not_found(what: str = "not found") -> HTTPException:
    return HTTPException(status_code=404, detail=what)
