"""Asks Claude one question through the Claude Code command, using this computer's existing login.

The text goes in through stdin, never the command line, and is never logged. Claude gets no tools, no settings and no
project files, and Claude Code saves no session."""

from __future__ import annotations

import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

MESSAGES = {
    "missing": "Claude Code isn't installed on this computer, or the app can't find it.",
    "signed_out": "Claude Code is signed out. Run `claude` in a terminal, sign in, then try again.",
    "limit": "You've reached your Claude usage limit. Try again later.",
    "timeout": "Claude took too long to answer. Try again.",
    "failed": "Claude couldn't answer this time. Try again.",
}


class ClaudeError(Exception):
    def __init__(self, kind: str):
        super().__init__(MESSAGES[kind])
        self.kind = kind


def skill_text(path: Path) -> str:
    """A skill file's instructions, without its frontmatter."""
    try:
        text = path.read_text("utf-8")
    except OSError:
        raise ClaudeError("failed") from None
    return re.sub(r"\A---\n.*?\n---\n", "", text, flags=re.S).strip()


def _error_kind(status: object, message: str) -> str:
    message = message.lower()
    if status == 401 or "login" in message or "logged in" in message:
        return "signed_out"
    if status == 429 or "limit" in message:
        return "limit"
    return "failed"


def ask(instructions: str, text: str, schema: dict, timeout: int = 120) -> dict:
    """Claude's answer as an object. The caller checks it against its own model."""
    exe = shutil.which("claude")
    if exe is None:
        raise ClaudeError("missing")
    with tempfile.TemporaryDirectory(prefix="journal-claude-", ignore_cleanup_errors=True) as tmp:
        prompt = Path(tmp) / "instructions.md"
        prompt.write_text(instructions, "utf-8")
        args = [exe, "-p", "--system-prompt-file", str(prompt), "--safe-mode", "--tools", "", "--strict-mcp-config",
                "--no-session-persistence", "--model", "sonnet", "--output-format", "json",
                "--json-schema", json.dumps(schema)]
        try:
            done = subprocess.run(args, input=text, capture_output=True, encoding="utf-8", errors="replace",
                                  timeout=timeout, cwd=tmp)
        except subprocess.TimeoutExpired:
            raise ClaudeError("timeout") from None
        except OSError:
            raise ClaudeError("failed") from None
    try:
        reply = json.loads(done.stdout)
    except ValueError:
        reply = None
    if not isinstance(reply, dict):
        reply = {"is_error": True, "result": done.stdout + done.stderr}
    if done.returncode or reply.get("is_error"):
        raise ClaudeError(_error_kind(reply.get("api_error_status"), str(reply.get("result") or "") + done.stderr))
    out = reply.get("structured_output")
    if not isinstance(out, dict):
        raise ClaudeError("failed")
    return out
