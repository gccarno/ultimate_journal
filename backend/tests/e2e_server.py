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
    uvicorn.run(app, host="127.0.0.1", port=port, log_level="warning")
