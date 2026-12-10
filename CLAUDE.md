# Ultimate Journal

Personal journaling + habits + CBT app. Spec: `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`.
Phase 1 plan (done): `docs/superpowers/plans/2026-12-09-phase1-web-app.md`. Modeled on the user's mequizme
(`C:\Users\gccar\Documents\databricks\mequizme`) + StudyDeck pattern.

## Layout
- `backend/` FastAPI + plain sqlite3. `app/core/` pure logic (rotation, habits, export, insights, store),
  `app/api/` one router per area, `create_app()` factory in `app/main.py`.
- `frontend/` React 18 + TS + Vite + TanStack Query. Pages in `src/pages/`, typed client in `src/api.ts`.
- `content/` built-in CBT prompts and thinking traps (JSON).

## Commands
- Backend tests: `cd backend && uv run pytest`
- Frontend tests: `cd frontend && npm test`; build: `npm run build`; e2e: `npm run e2e` (needs a build)
- Run: `cd backend && uv run journal` (serves `frontend/dist` at http://127.0.0.1:8000)

## Rules
- Dates are local `YYYY-MM-DD` and are always sent by the client; the backend never computes "today".
  In the frontend use `lib/dates.ts` (never `toISOString()` for dates).
- Every table has sync fields (`created_at, updated_at, deleted, dirty, device`); write through
  `app/core/store.py` (`upsert`/`soft_delete`), never hard-delete. Entry ids are `{date}_{slot}`,
  check-in ids `{habit_id}_{date}`, everything else UUID v4.
- An entry's prompt is pinned on first save; later saves never change it.
- Prompt rotation and habit streaks are pure functions that Phase 3 ports to Kotlin: keep them deterministic.
- Markdown export quotes all user text with `> `.
- UI: the light follows the slot (`data-light="dawn"|"dusk"`); chart colors in `styles.css` were checked
  with the dataviz palette validator; re-validate if you change them.
