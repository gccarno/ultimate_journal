import json
import subprocess

import pytest

from app.core import claude
from app.main import REPO_ROOT

SECRET = "Zoë felt low 😞\n# not a heading"
SCHEMA = {"type": "object"}


@pytest.fixture
def run(monkeypatch):
    """Replace the command. Set `run.result` to a CompletedProcess or an exception; `run.args`/`run.kw` record the call."""
    class Fake:
        result: object = None
        args: list = []
        kw: dict = {}

        def __call__(self, args, **kw):
            Fake.args, Fake.kw = args, kw
            if isinstance(self.result, Exception):
                raise self.result
            return self.result

        def reply(self, code=0, **body):
            self.result = subprocess.CompletedProcess([], code, json.dumps(body), "")
    fake = Fake()
    monkeypatch.setattr(claude.shutil, "which", lambda name: "C:/bin/claude.exe")
    monkeypatch.setattr(claude.subprocess, "run", fake)
    return fake


def test_returns_the_structured_output(run):
    run.reply(is_error=False, structured_output={"summary": "ok"})
    assert claude.ask("Be kind.", SECRET, SCHEMA) == {"summary": "ok"}


def test_journal_text_goes_through_stdin_only(run):
    run.reply(is_error=False, structured_output={})
    claude.ask("Be kind.", SECRET, SCHEMA)
    assert run.kw["input"] == SECRET and run.kw["encoding"] == "utf-8"
    assert not any("Zoë" in a for a in run.args)


def test_runs_without_tools_settings_or_a_saved_session(run):
    run.reply(is_error=False, structured_output={})
    claude.ask("Be kind.", SECRET, SCHEMA)
    a = run.args
    assert a[0] == "C:/bin/claude.exe" and "-p" in a
    for flag in ("--safe-mode", "--strict-mcp-config", "--no-session-persistence"):
        assert flag in a
    assert a[a.index("--tools") + 1] == ""
    assert a[a.index("--model") + 1] == "sonnet"
    assert json.loads(a[a.index("--json-schema") + 1]) == SCHEMA
    assert run.kw["timeout"] == 120
    assert str(REPO_ROOT) not in str(run.kw["cwd"])


def _kind(call=lambda: claude.ask("i", SECRET, SCHEMA)):
    with pytest.raises(claude.ClaudeError) as e:
        call()
    assert "Zoë" not in str(e.value)
    return e.value.kind


def test_missing(run, monkeypatch):
    monkeypatch.setattr(claude.shutil, "which", lambda name: None)
    assert _kind() == "missing"


def test_could_not_start(run):
    run.result = OSError("nope")
    assert _kind() == "failed"


def test_timeout(run):
    run.result = subprocess.TimeoutExpired("claude", 120)
    assert _kind() == "timeout"


@pytest.mark.parametrize("body,kind", [
    ({"result": "Not logged in · Please run /login"}, "signed_out"),
    ({"result": "x", "api_error_status": 401}, "signed_out"),
    ({"result": "You've hit your session limit"}, "limit"),
    ({"result": "x", "api_error_status": 429}, "limit"),
    ({"result": "Overloaded", "api_error_status": 529}, "failed"),
])
def test_errors(run, body, kind):
    run.reply(code=1, is_error=True, **body)
    assert _kind() == kind


@pytest.mark.parametrize("out", ["", "not json", "[]", '{"is_error": false}', '{"structured_output": "text"}'])
def test_unreadable_reply(run, out):
    run.result = subprocess.CompletedProcess([], 0, out, "")
    assert _kind() == "failed"


def test_plain_text_login_error(run):
    run.result = subprocess.CompletedProcess([], 1, "", "Please run /login")
    assert _kind() == "signed_out"


def test_skill_text():
    path = REPO_ROOT / ".claude" / "skills" / "week-review" / "SKILL.md"
    assert "disable-model-invocation: true" in path.read_text("utf-8")
    text = claude.skill_text(path)
    assert text.startswith("You help someone look back on one week")
    assert "disable-model-invocation" not in text


def test_skill_text_missing(tmp_path):
    assert _kind(lambda: claude.skill_text(tmp_path / "no.md")) == "failed"
