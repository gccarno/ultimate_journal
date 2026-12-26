"""Serves the built frontend over a throwaway database for Playwright. Usage: e2e_server.py <port>"""

import os
import sys
import tempfile
from pathlib import Path

import uvicorn

os.environ.setdefault("JOURNAL_ALLOWED_HOSTS", "127.0.0.1,localhost")
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.main import REPO_ROOT, create_app  # noqa: E402

if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8765
    tmp = Path(tempfile.mkdtemp(prefix="journal-e2e-"))
    app = create_app(db_path=tmp / "e2e.db", static_dir=REPO_ROOT / "frontend" / "dist")
    app.state.ask_claude = lambda instructions, text, schema: {  # never the real Claude in tests
        "summary": "You started the week low and ended it lighter. Finishing the slides took more out of you than you "
                   "expected, and Thursday's run came just before your best mood of the week.",
        "habit_comment": "Running is getting better. Late snacks held steady.",
        "prompts": [{"text": t, "reason": r} for t, r in (
            ("What else helped you feel lighter on Thursday?", "Your mood rose from 4 to 7 that day."),
            ("Which part of the slides was harder than you expected?", "You wrote about them three times."),
            ("What would make Friday's snack easier to skip?", "Friday was the only slip."),
            ("What does Monday's thought look like now?", "You weighed up needing to be perfect."),
            ("What is one thing from this week to repeat next week?", "It ended better than it began."))]}
    uvicorn.run(app, host="127.0.0.1", port=port, log_level="warning")
