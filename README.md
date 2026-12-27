# Ultimate Journal

A personal journaling, habits and CBT app. Phase 1 is a local web app; Phase 2 adds Google Cloud
(Firebase, managed with Terraform) and sync; Phase 3 adds an offline-first Kotlin Android companion.

- **Morning and evening check-ins** with mood, an intention or what went well, and a CBT prompt that rotates.
- **Habits** with goals (done/not done, or an amount), daily or N times a week, with streaks.
- **Thought records**: the classic CBT worksheet with thinking traps and before/after emotion ratings.
- **Quotes**: a short one each morning and evening, mostly from the Stoics and other philosophers. Add your own.
- **Worksheets**: six more guided CBT exercises, such as weighing up a belief or a fear ladder. Some ask you to come back
  and rate how it went. They are described in `content/worksheets.json`.
- **Week in review** (web only): each habit's last eight weeks with its trend, a summary of the week written by Claude, and
  prompts to reflect on. The summary needs [Claude Code](https://claude.com/claude-code) installed and signed in on the same
  computer, and sends that week's journal text to Claude only when you press the button. It isn't available in Docker.
  Everything else on the page works without it.
- **Dictation** on every text box (Chrome/Edge; hidden where the browser can't do it).
- **Insights** and **export**: Markdown laid out for an AI summary, plus a JSON backup you can restore.

Design: `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`.

## Run it

Needs Python 3.11+ with [uv](https://docs.astral.sh/uv/) and Node 20+.

One process (serves the built frontend at http://localhost:8010; port 8000 is used by another app on this machine):

```bash
cd frontend && npm install && npm run build
cd ../backend && JOURNAL_PORT=8010 uv run journal
```

In PowerShell: `$env:JOURNAL_PORT=8010; uv run journal`.

Development (hot reload; Vite proxies `/api` to the backend):

```bash
cd backend && uv run uvicorn app.main:create_app --factory --reload --port 8010
cd frontend && npm run dev        # http://localhost:5173
```

Data lives in `data/journal.db` (SQLite). Settings come from environment variables:
`JOURNAL_DB`, `JOURNAL_CONTENT`, `JOURNAL_ALLOWED_HOSTS` (default `127.0.0.1,localhost`).

## Cloud sync (Phase 2)

Sync is optional and off until you set it up. Your journal is kept in a dedicated Firebase project
that Terraform creates. Each device signs in with your Google account and can only reach
`users/<your uid>/` (see `infra/firestore.rules`). The contract the Android app follows is in
`docs/sync.md`.

1. Set up the cloud once: follow `infra/README.md` (`gcloud projects create`, `terraform apply`,
   turn on Google sign-in, then `uv run python ../scripts/render_env.py` from `backend/`).
2. Start the app with `JOURNAL_PORT=8010 uv run journal` and open **http://localhost:8010**. Firebase allows Google
   sign-in from `localhost` but not from `127.0.0.1`, so the app shows a link if you're on the other address.
3. Click **Sign in to sync**. After that it syncs when you sign in, when you click **Sync now**, and every
   5 minutes in the background (`JOURNAL_SYNC_INTERVAL`, in seconds; `0` turns the background sync off).

`uv run journal` reads `backend/.env` (gitignored); variables already set in the environment win.
`JOURNAL_HOST` and `JOURNAL_PORT` choose where it listens (default `127.0.0.1:8000`; use `JOURNAL_PORT=8010`,
or put it in `backend/.env`).

To check the live security rules after signing in: `cd backend && uv run python ../scripts/check_rules.py`.

### Docker

```bash
docker build -t ultimate-journal .
docker run -p 127.0.0.1:8080:8080 -v journal-data:/data --env-file backend/.env ultimate-journal
```

**The app has no login of its own.** Anyone who can reach it can read the journal, so publish the
port on `127.0.0.1` only. Hosting it (e.g. Cloud Run) has to wait until a login is added.

## Android (Phase 3)

An offline-first Kotlin + Compose + Room companion in `android/`: Today (morning/evening entries, habits),
thought records, reminders, and sync with the same Firebase project. Setup, signing key and emulator notes are in
`android/README.md`; the sync contract is `docs/sync.md`.

## Tests

```bash
cd backend && uv run pytest                           # API and core logic
cd frontend && npm test                               # components and pages
cd frontend && npm run build && npm run e2e           # a full day in a real browser
cd infra && terraform init -backend=false && terraform validate
cd android && ./gradlew testDebugUnitTest            # Android unit tests (see android/README.md for JAVA_HOME)
```

## Roadmap

1. **Local web app**: done.
2. **Cloud** (built; provisioning is a manual step): Terraform for a Firebase project (Firestore, Google sign-in, rules), web sync, Dockerfile.
3. **Android**: built; Kotlin + Compose + Room, offline-first, syncs through Firestore.
