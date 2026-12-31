# Ultimate Journal

Personal journaling + habits + CBT app. Spec: `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`.
Phase 1 plan (done): `docs/superpowers/plans/2026-12-09-phase1-web-app.md`.
Phase 2 plan: `docs/superpowers/plans/2026-12-10-phase2-cloud-sync.md`. Sync contract: `docs/sync.md`. Modeled on the user's mequizme
(`C:\Users\gccar\Documents\databricks\mequizme`) + StudyDeck pattern.

## Layout
- `backend/` FastAPI + plain sqlite3. `app/core/` pure logic (rotation, habits, export, insights, store),
  `app/api/` one router per area, `create_app()` factory in `app/main.py`.
- `frontend/` React 18 + TS + Vite + TanStack Query. Pages in `src/pages/`, typed client in `src/api.ts`.
- `backend/app/cloud/` Firestore sync: `firestore.py` (REST client), `auth.py` (tokens, stored account),
  `mapping.py` (row ↔ doc), `sync.py` (merge), `service.py` (session + background loop); routes in `app/api/cloud.py`.
  Tests use `tests/fake_firestore.py` (tokens `good-<uid>` / `rt-<uid>`); no real cloud in tests.
- `android/` Kotlin + Compose + Room + Hilt, package `com.ultimatejournal.app` under `app/src/main/kotlin/`:
  `core/` (pure rotation, habits, dates, timestamps), `data/` (Room, `JournalRepository`, `WriteRules`, `LocalStore`),
  `sync/` (`SyncEngine`, `Mapping`, Firestore remote, WorkManager), `auth/`, `notify/` (reminders), `di/`,
  `ui/` (one package per screen; pure screen logic in `*Logic.kt` with unit tests).
  See `android/README.md`.
- `fixtures/` JSON shared by backend and Android tests (rotation, habits, mapping).
- `infra/` Terraform for the dedicated Firebase project (local state, gitignored); `scripts/render_env.py`
  writes `backend/.env` from its outputs.
- `content/` built-in CBT prompts, thinking traps, worksheet templates, standard review prompts and quotes (JSON).
- Week in review (web only): `core/review.py` (habit trends), `core/claude.py` (runs the `claude` command), `api/reviews.py`,
  `pages/Review.tsx`. Claude's instructions are `.claude/skills/week-review/SKILL.md`; the app passes that file's text.

## Commands
- Backend tests: `cd backend && uv run pytest`
- Frontend tests: `cd frontend && npm test`; build: `npm run build`; e2e: `npm run e2e` (needs a build)
- Run: `cd backend && uv run journal` (loads `backend/.env`, serves `frontend/dist` at http://localhost:8000;
  use `localhost`, Firebase sign-in doesn't allow `127.0.0.1`)
- Android (from `android/`): `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew testDebugUnitTest`
  (`connectedDebugAndroidTest` needs a running emulator); `./gradlew --stop` afterwards (memory is low).
- Infra: `cd infra && terraform validate`. Never apply without the user's approval.

## Rules
- Dates are local `YYYY-MM-DD` and are always sent by the client; the backend never computes "today".
  In the frontend use `lib/dates.ts` (never `toISOString()` for dates).
- Every table has sync fields (`created_at, updated_at, deleted, dirty, device`); write through
  `app/core/store.py` (`upsert`/`soft_delete`), never hard-delete. Entry ids are `{date}_{slot}`,
  check-in ids `{habit_id}_{date}`, everything else UUID v4.
- An entry's prompt is pinned on first save; later saves never change it.
- Prompt rotation and habit streaks are pure functions that Phase 3 ports to Kotlin: keep them deterministic.
- Worksheets are described in `content/worksheets.json` and drawn by one form. Saved answers are keyed by field id:
  never rename or reuse a published template or field id, and keep answers and templates you don't know. A worksheet's `prompts` are the
  built-in prompts that offer it on Today; a prompt links to at most one.
- Editing `content/prompts.json` or `mapping.py` makes `fixtures/` stale: run `uv run python ../scripts/gen_mobile_fixtures.py`
  from `backend/`.
- `weekly_reviews` stays on this computer: never add it to `sync.ORDER` or `mapping.COLUMNS`. Claude's output and the user's
  answers are written separately (`reviews._change`), so neither overwrites the other.
- Journal text goes to Claude only when the user presses the button, through stdin, never argv or logs. Tests replace
  `app.state.ask_claude`; never run the real one on the user's journal. The app computes all figures, not Claude.
- The day's quote is a pure function of the date and the library (`core/quotes.py`, `core/Quotes.kt`, `fixtures/quotes.json`).
  A quote only goes into `content/quotes.json` after its wording is found in a public-domain copy of the book it cites.
- Markdown export quotes all user text with `> `.
- Sync (see `docs/sync.md`): the later `updatedAt` wins, a tie keeps local; pushes are conditional; clear `dirty`
  only where `updated_at` still matches; remote rows are applied by `sync._apply`, never `store.upsert`.
  No network calls inside a DB transaction. A new synced table must also be listed in `infra/firestore.rules`,
  deployed before the apps are updated. New synced columns must be added to `mapping.COLUMNS` (a test checks).
- Non-GET requests must be same-origin (middleware in `main.py`); the app has no login, so never expose it publicly.
- Never commit `backend/.env`, `infra/terraform.tfvars`, `infra/*.tfstate*` or `google-services.json`.
- Android: local writes go through `JournalRepository`/`WriteRules`; sync rows are applied with
  `LocalStore.applyIfNewer`, never DAO upserts. Rotation, streak and habit-grid code must match `fixtures/`.
  Never commit `android/app/google-services.json` (written by `render_env.py`).
- UI: the light follows the slot (`data-light="dawn"|"dusk"`); chart colors in `styles.css` were checked
  with the dataviz palette validator; re-validate if you change them.
