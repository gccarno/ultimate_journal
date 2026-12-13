# Ultimate Journal — journaling, habits & CBT (web → GCP → Android)

## Context
You want one personal app for morning and evening journaling with prompts, habit tracking with goals, and CBT exercises that help you notice and reframe unhelpful thoughts. Every text box gets dictation (speech-to-text). Entries can be exported for AI summaries. It reuses the approach from **mequizme + StudyDeck**:
- the web app is checked first (`C:\Users\gccar\Documents\databricks\mequizme`)
- Terraform then sets up Firebase on Google Cloud
- a Kotlin Android companion follows, which works offline and syncs through Firestore (`C:\Users\gccar\Documents\note_card_app\note_card_app`)

The repo `ultimate_journal` is empty (on `main`, with no commits yet).

## Decisions made with you
| Topic | Decision |
|---|---|
| Speech | **Dictation only** (speech → text). Uses the built-in Web Speech API on the web and Android's `SpeechRecognizer` (preferring offline) on the phone. No paid cloud speech service. |
| Web hosting | **Local now, host later.** It runs on the laptop, but ships with a Dockerfile and reads its settings from environment variables, so moving to Cloud Run later is small. |
| Privacy | **Security rules only** (same as mequizme). No end-to-end encryption. |
| AI | **Export only.** Markdown and JSON, with no calls to an AI from the app. |
| Daily flow | Approved as proposed (below). |
| Web stack | **A: the mequizme stack.** FastAPI + SQLite + React/Vite, with the backend syncing to Firestore using your own sign-in token. |

Approaches considered for the web app:
- **(A) mequizme stack: chosen.** Proven, easy to test in Python, and becomes one container later.
- **(B) React + Firestore directly, no backend: rejected.** No local database you own, the logic would live in the browser, and it breaks from your pattern.

## Product design
- **Morning check-in:**
  - mood (1–10)
  - intention for the day
  - one CBT prompt that rotates
  - today's habits shown as a list to look at, with nothing to fill in
- **Evening check-in:**
  - mood
  - habit check-off: yes/no, or a number against a goal
  - what went well
  - one reflection prompt
  - an "Open a thought record" button
- **Thought record** (on its own, or linked to an entry):
  - what happened
  - the automatic thought
  - emotions, each rated 0–100
  - thinking traps chosen from a fixed list: all-or-nothing thinking, overgeneralizing, mental filter, discounting the positive, mind reading, fortune telling, catastrophizing, emotional reasoning, should statements, labeling, personalizing
  - evidence for and against the thought
  - a balanced thought
  - each emotion re-rated afterwards
- **Prompts:**
  - a built-in library in `content/prompts.json`, tagged by `slot` (morning or evening) and `technique` (reframing, evidence, decatastrophizing, gratitude, values, behavioral activation, …)
  - rotation picks the least recently used prompt for the slot, with the date as a fixed tie-breaker so both apps pick the same prompt
  - you can add your own prompts, and they sync
- **Habits:**
  - each habit has a name, a type (`boolean` or `numeric` with a unit and a target), and a frequency (`daily`, or `weekly` with N times per week)
  - shown with a streak and a completion grid
  - archiving a habit keeps its history
- **Insights (web):** mood trend, habit completion rates, and the thinking traps that come up most often.
- **Export (web):**
  - Markdown for a date range, ordered by day, with clear headings that an AI can read easily
  - JSON for a full backup or restore

## Data model (the same in SQLite, Room and Firestore under `users/{uid}/…`)
Every record has an `id`, an `updatedAt` (client time, ISO in milliseconds), a `deleted` flag (a marker so a deleted record doesn't come back on the next sync), and `device`. Firestore docs also get a server-set `syncedAt`.
- `entries/{date}_{slot}`: `date`, `slot` (morning or evening), `mood`, `promptId`, `promptText`, `fields` (a JSON string: intention, answer, went_well, …). The ID is built from the date and slot on purpose, so an entry for the same day written on two devices settles to one record.
- `habits/{uuid}`: `name`, `kind`, `unit`, `target`, `frequency`, `perWeek`, `archived`, `sort`.
- `checkins/{habitId}_{date}`: `habitId`, `date`, `value`.
- `thoughtRecords/{uuid}`: `entryId?`, `situation`, `automaticThought`, `emotions` (a JSON string: `[{name, before, after}]`), `distortions` (an array), `evidenceFor`, `evidenceAgainst`, `balancedThought`.
- `prompts/{uuid}`: custom prompts only (`text`, `slot`, `technique`, `active`).

## Sync contract (`docs/sync.md`, modeled on mequizme's)
- **Pull:** for each collection, `where syncedAt > cursor orderBy syncedAt`.
- **Apply rule:** take the remote copy only if `remote.updatedAt > local.updatedAt`, so the latest edit wins. You're the only writer, so the simple rule is enough.
- **Push:** send local rows marked dirty, with `syncedAt = REQUEST_TIME`.
- **Deletes:** a deleted record stays as a marker for good. No hard deletes.
- **Firestore rules:** `users/{uid}/{document=**}` is readable and writable only when `request.auth.uid == uid`.
- **Web side:** reuses mequizme's approach, the browser's refresh token → backend ID token → Firestore REST. Code to adapt: `mequizme/backend/app/cloud/{auth,firestore,sync}.py`.

## Repo layout (one repo with `android/` inside; my call, so the sync contract and test data live next to both apps)
```
backend/   FastAPI app (app/api, app/core, app/db, app/cloud), pyproject (uv), tests/
frontend/  React 18 + TS + Vite, TanStack Query, react-router, firebase SDK, Vitest, Playwright e2e
content/   prompts.json, distortions.json
infra/     Terraform (phase 2)
android/   Kotlin app (phase 3)
fixtures/  shared test data for the logic the Kotlin app reimplements (scripts/gen_mobile_fixtures.py)
docs/      superpowers/specs/2026-12-09-ultimate-journal-design.md, sync.md
Dockerfile (backend serves the built frontend), CLAUDE.md
```

## Phases
**Phase 1: Web app, local only (no cloud).**
- Backend:
  - SQLite store with migrations
  - REST endpoints for entries, habits, check-ins, thought records, prompts and export
  - the logic the phone will reuse, written as pure functions in `app/core`: prompt rotation, streaks and weekly goals, Markdown export
- Frontend pages:
  - Today (morning and evening tabs)
  - Thought Record
  - Habits
  - History/Calendar
  - Insights
  - Export
- A `useDictation` hook on every text box. It is hidden on browsers without Web Speech support, such as Firefox.
- Test-driven development for the core logic, plus a Playwright test of a full day.

**Phase 2: Set up the cloud and sync.**
- Create the GCP project with `gcloud`. In `infra/`, copy mequizme's flat Terraform:
  - `versions.tf` (google and google-beta ~> 6)
  - `google_project_service` with `for_each`
  - `google_firebase_project`
  - the web app and Android app plus their config outputs
  - `google_firestore_database` (native, `ABANDON`)
  - the rules ruleset and its release
  - optional `sentry.tf`
- State stays local, with a commented-out `backend "gcs"` block.
- Then add backend sync and Google sign-in in the web app's UI, and a Dockerfile.
- Cloud Run, Artifact Registry and Secret Manager are deferred to a later "host it" step.

**Phase 2 decisions (2026-12-10):**
- **A new, dedicated GCP project** (the user's choice), not mequizme's. Journal data stays isolated.
- **No Sentry for now** (the user's choice). It can be added later as its own `sentry.tf`.
- My calls:
  - **Collections:** `entries`, `habits`, `checkins`, `thoughtRecords`, `prompts` under `users/{uid}/`.
    - Field names are camelCase.
    - `fields` and `emotions` are JSON strings; `distortions` is an array of strings.
    - `createdAt`/`updatedAt` are client ISO strings (UTC, ms, `Z`); `syncedAt` is a server timestamp.
    - `docs/sync.md` is the contract the Kotlin app follows.
  - **Rules:** the owner may read, create and update; **delete is denied** (deleted records stay as markers).
  - **Merge:** the later `updatedAt` wins, and a tie keeps the local copy.
    - Pushes are conditional on the cloud copy we compared against (`updateTime`, or `exists=false`). If the phone wrote in between, the write fails and the next sync decides again.
    - A row edited during a sync stays dirty.
  - **Sync triggers:** right after sign-in, "Sync now", and a background loop every 5 minutes (`JOURNAL_SYNC_INTERVAL`).
  - **Firebase web config** is served by the backend (`/api/cloud/status`), not baked into the build, so one set of env vars works locally and in Docker.
    - Env: `JOURNAL_FIREBASE_API_KEY`, `JOURNAL_FIREBASE_PROJECT`, `JOURNAL_FIREBASE_AUTH_DOMAIN`, `JOURNAL_FIREBASE_APP_ID`.
    - These are read from `backend/.env`, which `scripts/render_env.py` writes from `terraform output`.
  - **Sign in from `http://localhost:8000`:** Firebase authorizes `localhost` by default but not `127.0.0.1`. The UI says so if you're on `127.0.0.1`.
  - **Android app:** the Firebase Android app (`com.ultimatejournal.app`) is registered now, so Phase 3 gets its `google-services.json`.
  - **Dockerfile:** binds `0.0.0.0:8080` via `JOURNAL_HOST`/`JOURNAL_PORT`.
    - The app itself has no login, so it must not be exposed publicly until the "host it" step adds one.
    - Docker isn't installed on this machine, so the image build is checked later.

**Phase 3: Android companion.**
- Built with Kotlin, Compose with Material 3, Room, Hilt, KSP, and Firebase Auth and Firestore, on the same structure as StudyDeck.
- Offline-first: every edit goes to Room and is marked dirty.
- Sync through WorkManager: when the network returns, when the app opens, and with a manual button.
- `SpeechRecognizer` with `EXTRA_PREFER_OFFLINE` on every text field.
- Morning and evening reminder notifications.
- Ports of prompt rotation and streaks, checked against `fixtures/`.

## Calls I made (correct any)
- Monorepo, with `android/` inside the repo instead of a separate repo.
- Insights and export are web-only in v1. The phone is for capturing entries and checking off habits.
- The built-in prompt library is part of the code, not synced. Only custom prompts sync.
- Times are stored by local calendar date (`YYYY-MM-DD`). The day rolls over at local midnight.
- Sentry is included but optional, the same as mequizme.

## Verification
- **Phase 1:**
  - `uv run pytest` covers rotation, streaks, weekly goals, export and the API
  - `npm test` for the frontend, and a Playwright test: morning entry → evening check-in with habits → thought record → Markdown export contains all three
  - try dictation by hand in Chrome
- **Phase 2:**
  - `terraform validate` and `plan` show only the expected resources
  - sync unit tests with Firestore REST mocked, as in mequizme's `test_sync.py`
  - by hand: edit on the web → sync → the doc appears in the Firestore console; a rules test that a different uid is refused
- **Phase 3:**
  - JVM unit tests against `fixtures/`
  - Room migration tests
  - by hand on a device: airplane mode → journal by dictation → reconnect → the entry shows on the web after sync; edit the same entry on both apps → the later edit wins

## First step after approval
Commit this design as `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`. Then use superpowers:writing-plans to write a detailed plan for **Phase 1 only**. Phases 2 and 3 each get their own plan when we reach them.
