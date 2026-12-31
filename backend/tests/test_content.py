import json

import pytest

from app.core.content import load_content
from app.main import REPO_ROOT

DISTORTION_IDS = [
    "all_or_nothing", "overgeneralizing", "mental_filter", "discounting_positive", "mind_reading",
    "fortune_telling", "catastrophizing", "emotional_reasoning", "should_statements", "labeling",
    "personalizing",
]


def _write(tmp_path, prompts, distortions=None, worksheets=None, quotes=None):
    (tmp_path / "prompts.json").write_text(json.dumps(prompts))
    (tmp_path / "distortions.json").write_text(json.dumps(distortions or [
        {"id": "x", "name": "X", "description": "d", "example": "e"}]))
    (tmp_path / "worksheets.json").write_text(json.dumps(worksheets or []))
    (tmp_path / "review_prompts.json").write_text("[]")
    (tmp_path / "quotes.json").write_text(json.dumps(quotes or []))
    return tmp_path


def test_load_real_content():
    c = load_content(REPO_ROOT / "content")
    for slot in ("morning", "evening"):
        assert sum(p.slot == slot for p in c.prompts) >= 15
    ids = [p.id for p in c.prompts]
    assert len(ids) == len(set(ids))
    assert all(p.builtin for p in c.prompts)
    assert [d.id for d in c.distortions] == DISTORTION_IDS


def test_duplicate_prompt_id_rejected(tmp_path):
    p = {"id": "a", "text": "t", "slot": "morning", "technique": "values"}
    with pytest.raises(ValueError):
        load_content(_write(tmp_path, [p, p]))


def test_bad_slot_rejected(tmp_path):
    with pytest.raises(ValueError):
        load_content(_write(tmp_path, [{"id": "a", "text": "t", "slot": "noon", "technique": "values"}]))


def _template(**over):
    return {"id": "w", "name": "W", "when": "x", "title_field": "a",
            "fields": [{"id": "a", "kind": "text", "label": "A"}], **over}


@pytest.mark.parametrize("bad", [
    [_template(), _template()],
    [_template(fields=[{"id": "a", "kind": "text", "label": "A"}] * 2)],
    [_template(fields=[{"id": "a", "kind": "slider", "label": "A"}])],
    [_template(title_field="missing")],
    [_template(prompts=["no-such-prompt"])],
    [_template(prompts=["p"]), _template(id="w2", prompts=["p"])],
    [_template(fields=[{"id": "a", "kind": "text", "label": "A"},
                       {"id": "r", "kind": "rows", "label": "R", "add": "Add",
                        "columns": [{"id": "x", "kind": "rating", "label": "X"}]}])],
    [_template(fields=[{"id": "a", "kind": "text", "label": "A"},
                       {"id": "r", "kind": "rows", "label": "R", "add": "Add",
                        "columns": [{"id": "x", "kind": "text", "label": "X"}],
                        "later": {"label": "L", "columns": [{"id": "x", "kind": "rating", "label": "X"}]}}])],
])
def test_bad_worksheet_template_rejected(tmp_path, bad):
    with pytest.raises(ValueError):
        load_content(_write(tmp_path, [{"id": "p", "text": "t", "slot": "morning", "technique": "values"}], worksheets=bad))


def test_app_has_content(app):
    assert app.state.content.prompts
