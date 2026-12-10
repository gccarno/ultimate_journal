from app.core.content import Prompt
from app.core.rotation import pick_prompt


def P(i):
    return Prompt(id=i, text=i, slot="morning", technique="values")


CANDS = [P("a"), P("b"), P("c")]


def test_never_used_beats_used():
    assert pick_prompt(CANDS, {"a": "2026-12-01", "c": "2026-12-02"}, "2026-12-09").id == "b"


def test_oldest_used_wins():
    used = {"a": "2026-12-05", "b": "2026-12-01", "c": "2026-12-03"}
    assert pick_prompt(CANDS, used, "2026-12-09").id == "b"


def test_same_date_same_choice():
    picks = {pick_prompt(CANDS, {}, "2026-12-09").id for _ in range(5)}
    assert len(picks) == 1


def test_tie_broken_by_hash():
    # sha256("2026-12-09|a") = 42c7..., lowest of a/b/c; on another date the order differs.
    assert pick_prompt(CANDS, {}, "2026-12-09").id == "a"
    assert pick_prompt([P("b"), P("c")], {}, "2026-12-09").id == "b"


def test_empty_returns_none():
    assert pick_prompt([], {}, "2026-12-09") is None
