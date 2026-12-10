# Ultimate Journal

A personal journaling, habits and CBT app. Phase 1 is a local web app; Phase 2 adds Google Cloud
(Firebase, managed with Terraform) and sync; Phase 3 adds an offline-first Kotlin Android companion.

- **Morning and evening check-ins** with mood, an intention or what went well, and a CBT prompt that rotates.
- **Habits** with goals (done/not done, or an amount), daily or N times a week, with streaks.
- **Thought records**: the classic CBT worksheet with thinking traps and before/after emotion ratings.
- **Dictation** on every text box (Chrome/Edge; hidden where the browser can't do it).
- **Insights** and **export**: Markdown laid out for an AI summary, plus a JSON backup you can restore.

Design: `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`.

## Run it

Needs Python 3.11+ with [uv](https://docs.astral.sh/uv/) and Node 20+.

One process (serves the built frontend at http://127.0.0.1:8000):

```bash
cd frontend && npm install && npm run build
cd ../backend && uv run journal
```

Development (hot reload; Vite proxies `/api` to the backend):

```bash
cd backend && uv run uvicorn app.main:create_app --factory --reload
cd frontend && npm run dev        # http://localhost:5173
```

Data lives in `data/journal.db` (SQLite). Settings come from environment variables:
`JOURNAL_DB`, `JOURNAL_CONTENT`, `JOURNAL_ALLOWED_HOSTS` (default `127.0.0.1,localhost`).

## Tests

```bash
cd backend && uv run pytest                           # API and core logic
cd frontend && npm test                               # components and pages
cd frontend && npm run build && npm run e2e           # a full day in a real browser
```

## Roadmap

1. **Local web app** (this): done.
2. **Cloud**: Terraform for a Firebase project (Firestore, Google sign-in, rules), web sync, Dockerfile.
3. **Android**: Kotlin + Compose + Room, offline-first, syncs through Firestore.
