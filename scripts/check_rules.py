"""Check the live Firestore rules with the signed-in account (manual; needs a prior sign-in).

Run from backend/ after signing in through the app:
    uv run python ../scripts/check_rules.py

Uses JOURNAL_FIREBASE_* from backend/.env and the refresh token stored in data/journal.db.
Prints PASS or FAIL per check. Nothing is changed: the delete check targets a doc that
doesn't exist, so even broken rules would delete nothing.
"""

from __future__ import annotations

import os
import sqlite3
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "backend"))

import httpx  # noqa: E402

from app.cloud.auth import TokenSource  # noqa: E402
from app.server import ENV_FILE, load_env_file  # noqa: E402

API = "https://firestore.googleapis.com/v1"


def main() -> int:
    load_env_file(ENV_FILE)
    api_key, project = os.environ.get("JOURNAL_FIREBASE_API_KEY"), os.environ.get("JOURNAL_FIREBASE_PROJECT")
    if not (api_key and project):
        print("JOURNAL_FIREBASE_API_KEY / JOURNAL_FIREBASE_PROJECT not set; run scripts/render_env.py first")
        return 2
    db = Path(os.environ.get("JOURNAL_DB", ROOT / "data" / "journal.db"))
    conn = sqlite3.connect(db)
    acct = conn.execute("SELECT uid, refresh_token FROM cloud_account").fetchone()
    conn.close()
    if not acct:
        print("Not signed in: sign in through the app first")
        return 2
    uid, refresh_token = acct
    with httpx.Client(timeout=30) as http:
        headers = {"Authorization": f"Bearer {TokenSource(http, api_key, refresh_token)()}"}
        root = f"{API}/projects/{project}/databases/(default)/documents"
        checks = [
            ("read another user's entries is refused", "GET", f"{root}/users/someone-else/entries", 403),
            ("delete one of your own docs is refused", "DELETE", f"{root}/users/{uid}/entries/rules-check-nonexistent", 403),
            ("read your own entries is allowed", "GET", f"{root}/users/{uid}/entries?pageSize=1", 200),
            ("read your own worksheets is allowed", "GET", f"{root}/users/{uid}/worksheets?pageSize=1", 200),
            ("read your own quotes is allowed", "GET", f"{root}/users/{uid}/quotes?pageSize=1", 200),
            ("read an unlisted collection is refused", "GET", f"{root}/users/{uid}/rules-check-unlisted?pageSize=1", 403),
        ]
        failed = 0
        for label, method, url, want in checks:
            got = http.request(method, url, headers=headers).status_code
            ok = got == want
            failed += not ok
            print(f"{'PASS' if ok else 'FAIL'}  {label} (HTTP {got}, expected {want})")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
