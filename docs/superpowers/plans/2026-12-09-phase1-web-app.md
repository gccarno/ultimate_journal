# Ultimate Journal Phase 1 (Local Web App) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a local web app for morning and evening journaling with CBT prompts that rotate, habits with goals, thought records, dictation on every text box, insights, and export to Markdown and JSON.

**Architecture:** A FastAPI backend with plain `sqlite3`, following the structure of mequizme (`C:\Users\gccar\Documents\databricks\mequizme\backend`). It uses a `create_app(...)` factory, `app/core` for pure logic, and `app/api` for one router per area. A React 18 + TypeScript + Vite frontend uses TanStack Query, and Vite forwards `/api` to the backend in development. When `frontend/dist` exists, the backend serves it, so the whole app runs as one process. Every record already carries the sync fields (`updated_at`, `deleted`, `dirty`, `device`), so Phase 2 adds sync without changing the database layout.

**Tech Stack:** Python ≥3.11, uv, FastAPI, pydantic v2, uvicorn, pytest. React 18, TypeScript 5, Vite 6, @tanstack/react-query 5, react-router-dom 6, Vitest + Testing Library + jsdom, Playwright.

**Spec:** `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`

## Global Constraints
- **No cloud.** No Firebase, no network calls and no AI calls in Phase 1.
- **Speech is dictation only.** Use the browser's `SpeechRecognition` / `webkitSpeechRecognition`. Hide the mic button when the browser doesn't support it.
- **Settings come from environment variables:** `JOURNAL_DB` (default `<repo>/data/journal.db`), `JOURNAL_CONTENT` (default `<repo>/content`), `JOURNAL_ALLOWED_HOSTS` (default `127.0.0.1,localhost`). The server binds to `127.0.0.1:8000`.
- **Dates:** dates are `YYYY-MM-DD` strings on the local calendar, and the **frontend always sends the date**. The backend never works out "today" itself. Timestamps are ISO-8601 UTC with milliseconds, for example `2026-12-09T07:15:02.123Z`.
- **Fields on every record:**
  - `id TEXT PK`
  - `created_at`
  - `updated_at`
  - `deleted INTEGER 0/1`: deletes are soft
  - `dirty INTEGER 0/1`: set to 1 on every write
  - `device TEXT`: `'web'`

  Read endpoints leave out `deleted=1` rows unless the caller passes `include_deleted=true`.
- **Fixed IDs:**
  - entries: `f"{date}_{slot}"`
  - check-ins: `f"{habit_id}_{date}"`
  - every other record: UUID v4
- **Slots:** `morning`, `evening`. Mood is an integer from 1 to 10, or null. Emotion ratings are integers from 0 to 100.
- **Habits:**
  - `kind`: `boolean` or `numeric`
  - `frequency`: `daily` or `weekly`
  - `per_week`: 1–7, required when the frequency is weekly
  - `target`: a number above 0, required when the kind is numeric
- **Thinking traps** (the ids, in this order): `all_or_nothing, overgeneralizing, mental_filter, discounting_positive, mind_reading, fortune_telling, catastrophizing, emotional_reasoning, should_statements, labeling, personalizing`.

## Review Focus
1. **Dictation must never lose typed text.** Dictated words are added after the existing text with a space, never replacing it. If the browser denies microphone access or recognition fails, show an inline message and keep the text as it was. *(Task 11: `DictationField.test.tsx`)*
2. **An entry's prompt is pinned.** Once an entry is saved, reopening it, even on a past date, shows the same prompt text. This holds even if the prompt is later deactivated or deleted, or the built-in library changes. *(Task 6: `test_saved_entry_keeps_prompt_after_prompt_deleted`)*
3. **Habit edits recalculate correctly.**
   - Unchecking a boolean habit or setting a numeric habit to 0 breaks the day.
   - Days before a habit was created don't count against it.
   - Today not being done yet doesn't break the current streak.

   *(Task 4: `test_streak_*`)*
4. **History survives archiving and deleting.** An archived habit and a deleted custom prompt still appear correctly in history and in the export of past days. *(Task 7: `test_archived_habit_checkins_in_history`; Task 9: `test_export_includes_archived_habit_and_pinned_prompt`)*
5. **Export holds up with awkward input.**
   - An empty date range gives a valid document that says "No entries".
   - A user's text that contains lines starting with `#` must not break the heading layout. Every user text block is written as a `> ` blockquote.

   *(Task 9: `test_export_empty_range`, `test_export_quotes_user_text`)*

---

### Task 1: Backend scaffold, database schema, health check

**Files:**
- Create:
  - `backend/pyproject.toml`
  - `backend/app/__init__.py`
  - `backend/app/main.py`
  - `backend/app/server.py`
  - `backend/app/core/__init__.py`
  - `backend/app/core/db.py`
  - `backend/app/core/clock.py`
  - `backend/app/api/__init__.py`
  - `backend/app/api/deps.py`
  - `.gitignore`
- Test:
  - `backend/tests/conftest.py`
  - `backend/tests/test_db.py`

**Interfaces:**
- Produces:
  - `create_app(content_dir: Path | None = None, db_path: Path | str | None = None, static_dir: Path | None = None) -> FastAPI`. It puts `app.state.db: Database` and `app.state.content: Content` in place. `Content` comes from Task 2, so for now stub it as `None` and wire it in Task 2.
  - `Database(path)`:
    - `.connect() -> ContextManager[sqlite3.Connection]`: sets `row_factory=sqlite3.Row`, turns on `PRAGMA foreign_keys`, commits on exit
    - `.init()`: runs `SCHEMA` and sets `PRAGMA user_version = 1`
  - `clock.now_iso() -> str`, which tests can monkeypatch.
  - `deps.get_conn(request) -> Iterator[sqlite3.Connection]`, a FastAPI dependency.
  - `GET /api/health` → `{"ok": true}`.
  - `server.main()` runs uvicorn on 127.0.0.1:8000. Add it as `[project.scripts] journal = "app.server:main"`.
  - Fixture `client` (a TestClient over a temporary database) in `conftest.py`. Set `JOURNAL_ALLOWED_HOSTS=testserver`, as mequizme's `conftest.py` does.
- `SCHEMA` creates the tables `entries`, `habits`, `checkins`, `thought_records` and `prompts`. Each gets the shared columns from Global Constraints plus:
  - `entries`: `date TEXT, slot TEXT CHECK(slot IN ('morning','evening')), mood INTEGER, prompt_id TEXT, prompt_text TEXT, fields TEXT` (JSON)
  - `habits`: `name, kind, unit, target REAL, frequency, per_week INTEGER, archived INTEGER, sort INTEGER`
  - `checkins`: `habit_id, date, value REAL`
  - `thought_records`: `entry_id, date, situation, automatic_thought, emotions` (JSON), `distortions` (JSON array), `evidence_for, evidence_against, balanced_thought`
  - `prompts`: `text, slot, technique, active INTEGER`

  Add indexes on `entries(date)`, `checkins(habit_id, date)` and `thought_records(date)`.
- Add `TrustedHostMiddleware` using `JOURNAL_ALLOWED_HOSTS`.

- [ ] **Step 1:** Write `test_db.py`. `test_schema_creates_tables` checks that all 5 tables exist and that `user_version == 1`. `test_health(client)` checks that `GET /api/health` returns 200 with `{"ok": True}`. `test_rejects_foreign_host` checks that a request with header `Host: evil.com` gets 400.
- [ ] **Step 2:** Run `cd backend && uv run pytest tests/test_db.py -v`. Expected: it fails because `app.main` can't be imported.
- [ ] **Step 3:** Write the files listed. Copy `pyproject.toml` from mequizme, keeping only `fastapi`, `pydantic`, `uvicorn[standard]`, and dev `pytest`, `httpx`. `.gitignore` covers `data/`, `.venv/`, `node_modules/`, `frontend/dist/`, `__pycache__/`, `.env`, `test-results/` and `playwright-report/`.
- [ ] **Step 4:** Run the same command. Expected: 3 passed.
- [ ] **Step 5:** Commit: `feat(backend): scaffold FastAPI app, SQLite schema, host guard`.

### Task 2: Prompt library and thinking-trap content

**Files:**
- Create:
  - `content/prompts.json`
  - `content/distortions.json`
  - `backend/app/core/content.py`
- Test: `backend/tests/test_content.py`

**Interfaces:**
- Produces:
  - `Prompt` (a pydantic model): `id: str, text: str, slot: Literal["morning","evening"], technique: str, builtin: bool`
  - `Distortion`: `id, name, description, example`
  - `Content`: `prompts: list[Prompt], distortions: list[Distortion]`
  - `load_content(dir: Path) -> Content`, which raises `ValueError` on a duplicate id or a bad slot
  - `create_app` stores the result in `app.state.content`
- `prompts.json`:
  - at least 15 morning and 15 evening prompts
  - ids like `m-reframe-01` and `e-evidence-03`
  - techniques from `reframing, evidence, decatastrophizing, gratitude, values, behavioral_activation, self_compassion, problem_solving`
- `distortions.json` holds the 11 ids from Global Constraints, in that order, each with a short plain-language description and an example.

- [ ] **Step 1:** Write the tests:
  - `test_load_real_content`: at least 15 prompts per slot, all prompt ids unique, and the distortion ids equal the list in Global Constraints.
  - `test_duplicate_prompt_id_rejected(tmp_path)`: expects `pytest.raises(ValueError)`.
  - `test_bad_slot_rejected(tmp_path)`.
- [ ] **Step 2:** Run `uv run pytest tests/test_content.py -v`. Expected: FAIL.
- [ ] **Step 3:** Write the JSON files and `content.py`, and wire `load_content` into `create_app`.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat: CBT prompt library and thinking-trap list`.

### Task 3: Prompt rotation (pure logic, ported to Kotlin in Phase 3)

**Files:**
- Create: `backend/app/core/rotation.py`
- Test: `backend/tests/test_rotation.py`

**Interfaces:**
- Produces: `pick_prompt(candidates: list[Prompt], last_used: dict[str, str], date: str) -> Prompt | None`.
  - `last_used` maps a prompt id to the latest date it was used.
  - It returns `None` only when `candidates` is empty.
- The algorithm is fixed, so both apps make the same choice:

```python
def _key(p, last_used, date):
    tie = hashlib.sha256(f"{date}|{p.id}".encode()).hexdigest()
    return (last_used.get(p.id, ""), tie)   # never-used ("") sorts first, then oldest; hash breaks ties
return min(candidates, key=...)
```

- [ ] **Step 1:** Write the tests:
  - `test_never_used_beats_used`
  - `test_oldest_used_wins`
  - `test_same_date_same_choice` (a fixed result over several calls)
  - `test_tie_broken_by_hash` (assert the exact expected id for a fixed candidate set and date; compute it once and hard-code it)
  - `test_empty_returns_none`
- [ ] **Step 2:** Run `uv run pytest tests/test_rotation.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(core): deterministic least-recently-used prompt rotation`.

### Task 4: Habit progress (streaks and weekly goals, also ported in Phase 3)

**Files:**
- Create: `backend/app/core/habits.py`
- Test: `backend/tests/test_habits_core.py`

**Interfaces:**
- Produces:
  - `HabitSpec`: `kind, target: float | None, frequency, per_week: int | None, start_date: str`. `start_date` is the date part of `created_at`.
  - `is_met(spec, value: float | None) -> bool`. For `boolean`: `value >= 1`. For `numeric`: `value >= target`. `None` → False.
  - `current_streak(spec, values: dict[str, float], today: str) -> int`
  - `week_progress(spec, values, today) -> tuple[int, int]`, meaning (days met this ISO week, goal). The goal is `per_week`, or 7 for a daily habit.
  - `completion_grid(spec, values, start: str, end: str) -> list[dict]` → `[{date, value, met, before_start}]`
- Rules:
  - **Daily habits:** count consecutive met days going back. If today isn't met, start from yesterday. Stop at the first day that isn't met, or at `start_date`.
  - **Weekly habits:** weeks run Monday to Sunday. A week counts if at least `per_week` of its days were met. If the current week isn't complete yet, start from the previous week. The week that contains `start_date` counts only if its goal was met. It never breaks the streak.

- [ ] **Step 1:** Write the tests:
  - `test_is_met_boolean_and_numeric`: 0 is not met, and a value equal to the target is met.
  - `test_streak_daily_counts_back`
  - `test_streak_today_unmet_does_not_break`
  - `test_streak_unchecked_day_breaks`
  - `test_streak_stops_at_start_date`
  - `test_streak_weekly_counts_weeks`
  - `test_streak_weekly_current_week_incomplete_does_not_break`
  - `test_week_progress`
  - `test_grid_marks_before_start`

  Use fixed dates around Monday 2026-12-07.
- [ ] **Step 2:** Run `uv run pytest tests/test_habits_core.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it with the standard library's `date`.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(core): habit streaks, weekly goals, completion grid`.

### Task 5: Record store (shared upsert and soft-delete helpers)

**Files:**
- Create: `backend/app/core/store.py`
- Test: `backend/tests/test_store.py`

**Interfaces:**
- Produces:
  - `upsert(conn, table: str, id: str, values: dict) -> dict`
    - Inserts the row, or updates it.
    - Always sets `updated_at=now_iso()`, `dirty=1`, `device='web'` and `deleted=0`.
    - Sets `created_at` only when inserting.
    - Returns the row as a dict, with JSON columns decoded.
  - `get(conn, table, id) -> dict | None`
  - `list_rows(conn, table, where: str = "", params=(), include_deleted=False, order="") -> list[dict]`
  - `soft_delete(conn, table, id) -> bool`: sets `deleted=1, dirty=1`, updates `updated_at`, and returns False if the row is missing.
  - `JSON_COLUMNS = {"entries": {"fields"}, "thought_records": {"emotions", "distortions"}}`, so these columns are encoded and decoded automatically.
  - `table` is checked against a fixed allowlist of the 5 table names.

- [ ] **Step 1:** Write the tests:
  - `test_upsert_insert_then_update_keeps_created_at` (monkeypatch `clock.now_iso`)
  - `test_soft_delete_hides_from_list`
  - `test_include_deleted`
  - `test_json_round_trip`
  - `test_unknown_table_rejected`
  - `test_upsert_after_delete_revives`
- [ ] **Step 2:** Run `uv run pytest tests/test_store.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(core): record store with sync fields and soft delete`.

### Task 6: Entries and the Today endpoint

**Files:**
- Create:
  - `backend/app/api/entries.py`
  - `backend/app/api/prompts.py`
  - `backend/app/core/prompts.py`
- Test: `backend/tests/test_entries_api.py`

**Interfaces:**
- Consumes: `store.*`, `pick_prompt`, `app.state.content`.
- Produces:
  - `core.prompts.candidates(conn, content, slot) -> list[Prompt]`: the built-in prompts plus active custom prompts that aren't deleted (`builtin=False`).
  - `core.prompts.last_used(conn, slot) -> dict[str, str]`: the max `date` per `prompt_id` across entries that aren't deleted.
  - `GET /api/days/{date}` → `{date, morning: Entry | None, evening: Entry | None, suggested: {morning: Prompt | None, evening: Prompt | None}}`. A slot gets a suggestion only when it has no entry.
  - `PUT /api/entries/{date}/{slot}`
    - Body: `{mood?: int 1–10, prompt_id?: str, prompt_text?: str, fields: dict[str, str]}`.
    - Returns the Entry.
    - When the entry is first created, `prompt_id` and `prompt_text` are required and stored as sent.
    - On later saves, the stored prompt is kept and the body's prompt is ignored.
  - `DELETE /api/entries/{date}/{slot}` → 204.
  - `GET /api/entries?start=&end=` → `list[Entry]`, ordered by date and then slot (morning first).
  - The Entry JSON is `{id, date, slot, mood, prompt_id, prompt_text, fields, created_at, updated_at}`.
  - Custom prompts:
    - `GET /api/prompts?slot=` (built-in and custom together)
    - `POST /api/prompts` `{text, slot, technique}` → Prompt
    - `PATCH /api/prompts/{id}` `{text?, active?}`
    - `DELETE /api/prompts/{id}`
    - Built-in prompts can't be changed: return 403 on them.
  - Validation errors return 422: a bad date format, a bad slot, mood out of range, or an unknown field type.

- [ ] **Step 1:** Write the tests:
  - `test_empty_day_has_suggestions`
  - `test_put_then_get_entry`
  - `test_second_put_keeps_original_prompt`
  - `test_saved_entry_keeps_prompt_after_prompt_deleted` (create a custom prompt → save an entry with it → delete the prompt → `GET /api/days/{date}` still shows `prompt_text`)
  - `test_rotation_skips_recently_used` (save an entry with the suggested prompt on day 1 → day 2 suggests a different one)
  - `test_mood_out_of_range_422`
  - `test_bad_date_422`
  - `test_builtin_prompt_patch_403`
  - `test_delete_entry_hides_it`
- [ ] **Step 2:** Run `uv run pytest tests/test_entries_api.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it. Register the routers in `create_app`.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(api): daily entries with pinned rotating prompts, custom prompts`.

### Task 7: Habits and check-ins API

**Files:**
- Create: `backend/app/api/habits.py`
- Test: `backend/tests/test_habits_api.py`

**Interfaces:**
- Consumes: `store.*`, `core.habits.*`.
- Produces:
  - `GET /api/habits?date=&include_archived=false` → `list[HabitView]`, ordered by `sort` and then `name`.
  - `HabitView` = the habit's own fields plus `{value_today: float | None, met_today: bool, streak: int, week: [done, goal]}`, all computed for `date`.
  - `POST /api/habits` `{name, kind, unit?, target?, frequency, per_week?}` → HabitView. Rules that combine fields are checked here and return 422 when broken (numeric needs `target`, weekly needs `per_week`).
  - `PATCH /api/habits/{id}` with any editable field, plus `archived`.
  - `DELETE /api/habits/{id}`: a soft delete.
  - `PUT /api/checkins/{habit_id}/{date}` `{value: float}`. A value of 0 unchecks the habit and keeps the row. Returns the HabitView for that date.
  - `GET /api/habits/{id}/grid?start=&end=` → `completion_grid` output.

- [ ] **Step 1:** Write the tests:
  - `test_create_boolean_and_numeric`
  - `test_numeric_without_target_422`
  - `test_weekly_without_per_week_422`
  - `test_checkin_updates_streak_and_week`
  - `test_uncheck_sets_zero_and_breaks`
  - `test_archived_hidden_by_default`
  - `test_archived_habit_checkins_in_history` (archive → the grid and `GET /api/checkins?start=&end=` still return the old values)

  Also add `GET /api/checkins?start=&end=` → `list[{habit_id, date, value}]`. History and export need it.
- [ ] **Step 2:** Run `uv run pytest tests/test_habits_api.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(api): habits with goals, check-ins, streaks`.

### Task 8: Thought records API

**Files:**
- Create: `backend/app/api/thoughts.py`
- Test: `backend/tests/test_thoughts_api.py`

**Interfaces:**
- Produces:
  - `GET /api/distortions` → `list[Distortion]`.
  - `POST /api/thought-records` → ThoughtRecord.
    - Body: `{date, entry_id?, situation, automatic_thought, emotions: [{name: str, before: int 0–100, after: int 0–100 | None}], distortions: list[str], evidence_for, evidence_against, balanced_thought}`.
    - Unknown distortion ids return 422.
    - Only `date` and `automatic_thought` are required. Every other text field defaults to `""`, so a half-finished record can be saved.
  - `PUT /api/thought-records/{id}` (same body).
  - `GET /api/thought-records?start=&end=`.
  - `GET /api/thought-records/{id}`.
  - `DELETE /api/thought-records/{id}`.

- [ ] **Step 1:** Write the tests:
  - `test_create_minimal_record`
  - `test_full_record_round_trip`
  - `test_unknown_distortion_422`
  - `test_emotion_out_of_range_422`
  - `test_linked_to_entry`
  - `test_list_by_range`
  - `test_delete`
- [ ] **Step 2:** Run `uv run pytest tests/test_thoughts_api.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(api): CBT thought records`.

### Task 9: Export (Markdown for AI, JSON backup and restore)

**Files:**
- Create:
  - `backend/app/core/export.py`
  - `backend/app/api/export.py`
- Test: `backend/tests/test_export.py`

**Interfaces:**
- Consumes: entries, check-ins, habits (archived included), thought records, distortions (for display names).
- Produces:
  - `render_markdown(start, end, entries, habits, checkins, thoughts, distortions) -> str`
  - `GET /api/export/markdown?start=&end=` → `text/markdown`, with `Content-Disposition: attachment; filename="journal_{start}_{end}.md"`.
  - `GET /api/export/json` → `{version: 1, exported_at, entries, habits, checkins, thought_records, prompts}`. Every non-deleted row of every table, without `dirty`.
  - `POST /api/import/json` (same shape) → `{imported: {table: count}}`.
    - It upserts each row by id, keeping its original `created_at`. `updated_at` is set to the time of the import.
    - The `version` must be 1, otherwise 422.
- The Markdown layout is fixed, so the AI gets the same structure every time:

```
# Journal export: {start} to {end}
_Generated {exported_at}. {n_days} days with entries._

## {YYYY-MM-DD} ({Weekday})
### Morning: mood {m}/10
**Intention**
> ...
**Prompt:** {prompt_text}
> answer...
### Evening: mood {m}/10
**Habits:** Meditate ✓ · Read 20/30 pages ✗ · ...
**What went well**
> ...
**Prompt:** ...
> ...
### Thought record
- **Situation:** > ...   (each field as a quoted block)
- **Thinking traps:** Catastrophizing, Mind reading
- **Emotions:** anxious 80 → 40
```

  - Days with nothing recorded are left out.
  - Habits show only for days that have check-ins.
  - Every user text is quoted line by line with `> `.
  - An empty range gives the header plus `_No entries in this range._`.

- [ ] **Step 1:** Write the tests:
  - `test_export_full_day` (one fixed snapshot string for one seeded day)
  - `test_export_empty_range`
  - `test_export_quotes_user_text` (an answer containing `"# not a heading\nline2"` → each line starts with `> `)
  - `test_export_includes_archived_habit_and_pinned_prompt`
  - `test_json_round_trip` (export → new temp database → import → export matches, ignoring `updated_at`)
  - `test_import_bad_version_422`
- [ ] **Step 2:** Run `uv run pytest tests/test_export.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat: Markdown export for AI summaries, JSON backup/restore`.

### Task 10: Insights API

**Files:**
- Create:
  - `backend/app/core/insights.py`
  - `backend/app/api/insights.py`
- Test: `backend/tests/test_insights.py`

**Interfaces:**
- Produces: `GET /api/insights?start=&end=`, which returns:

  ```
  {
    mood: [{date, morning, evening}],
    habits: [{habit_id, name, rate: float, met: int, possible: int}],
    distortions: [{id, name, count}],
    emotion_shift: {records: int, avg_before: float | None, avg_after: float | None}
  }
  ```

  - `possible` for a daily habit is the number of days in the range from the habit's start onwards. For a weekly habit it's `per_week` × the number of weeks in the range.
  - `distortions` is sorted by count, highest first, and leaves out traps with a count of 0.

- [ ] **Step 1:** Write the tests:
  - `test_mood_series`
  - `test_habit_rates_daily_and_weekly`
  - `test_top_distortions_sorted`
  - `test_emotion_shift_averages`
  - `test_empty_range`
- [ ] **Step 2:** Run `uv run pytest tests/test_insights.py -v`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5:** Commit: `feat: insights (mood, habit rates, thinking traps)`.

### Task 11: Frontend scaffold, API client, dictation

**Files:**
- Create: `frontend/` with `package.json`, `vite.config.ts`, `tsconfig.json`, `index.html` and `src/`:
  - `main.tsx`, `App.tsx`: routes and a nav bar
  - `api.ts`
  - `types.ts`
  - `lib/dates.ts`
  - `lib/useDictation.ts`
  - `components/DictationField.tsx`
  - `styles.css`
- Test:
  - `src/lib/dates.test.ts`
  - `src/components/DictationField.test.tsx`

**Interfaces:**
- Consumes: every endpoint from Tasks 6–10.
- Produces:
  - **package.json:** copy mequizme's `package.json` scripts (`dev`, `build`, `test`, `e2e`) and its `vite.config.ts` (the `/api` proxy to 127.0.0.1:8000, Vitest on jsdom). Leave out firebase, sentry and markdown.
  - **`types.ts`:** TS types that mirror the API: `Entry`, `Prompt`, `HabitView`, `ThoughtRecord`, `Distortion`, `Insights`.
  - **`api.ts`:** one typed function per endpoint, for example `getDay(date)`, `saveEntry(date, slot, body)` and `checkin(habitId, date, value)`. A non-2xx response throws `ApiError` with `status` and `detail`.
  - **`lib/dates.ts`:** `todayLocal(): string` (the local `YYYY-MM-DD`, never `toISOString`), `addDays(date, n)`, `weekdayName(date)`.
  - **`useDictation({onText}) -> {supported: boolean, listening: boolean, error: string | null, start(), stop()}`:**
    - Uses `window.SpeechRecognition ?? window.webkitSpeechRecognition` with `continuous=true`, `interimResults=false` and `lang=navigator.language`.
    - Each final result calls `onText(transcript)`.
    - A `not-allowed` error sets `error = "Microphone access was blocked."`.
  - **`<DictationField label value onChange multiline? />`:**
    - A textarea (or input) plus a mic button that shows only when `supported` is true.
    - Dictated text is added as `value ? value.trimEnd() + " " + text : text`.
    - The button has `aria-label` "Start dictation" / "Stop dictation", and the error shows in a `role="alert"` element.
  - **`App.tsx`:** routes `/` (Today), `/thought/new`, `/thought/:id`, `/habits`, `/history`, `/insights`, `/export`, plus the nav. Pages are placeholders until Tasks 12–15.

- [ ] **Step 1:** Write the tests:
  - `dates.test.ts`: `todayLocal` uses the local date (fake timers at `2026-12-09T23:30:00` local).
  - `DictationField.test.tsx`:
    - `hides mic when unsupported`
    - `appends dictated text with a space` (a fake `SpeechRecognition` on `window` fires `onresult`; starting value `"hello"` → `"hello world"`)
    - `shows alert on not-allowed and keeps text`
- [ ] **Step 2:** Run `cd frontend && npm install && npm test`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run `npm test && npm run build`. Expected: tests pass and the build succeeds.
- [ ] **Step 5:** Commit: `feat(frontend): scaffold, typed API client, dictation field`.

### Task 12: Today page (morning and evening)

**Files:**
- Create:
  - `frontend/src/pages/Today.tsx`
  - `frontend/src/components/MoodPicker.tsx`
  - `frontend/src/components/HabitCheck.tsx`
- Test: `frontend/src/pages/Today.test.tsx`

**Interfaces:**
- Consumes: `getDay`, `saveEntry`, `listHabits(date)`, `checkin`, `DictationField`.
- Produces:
  - **Layout:** a date navigator (← date →, defaulting to `todayLocal()`, with `?date=` in the URL) and Morning / Evening tabs. Before 2pm local time the Morning tab opens by default; after that, Evening.
  - **Morning:** `MoodPicker` (1–10 buttons), an "Intention" field, the prompt text with an answer field, and today's habits as a read-only list.
  - **Evening:**
    - `MoodPicker`
    - `HabitCheck` rows: a checkbox for a boolean habit; for a numeric habit, a number input with "/ {target} {unit}" next to it and a ✓ when the target is met
    - a "What went well" field
    - the prompt and answer
    - an "Open a thought record" link to `/thought/new?date={date}&entry={date}_evening`
  - **Saving:** autosaves 800 ms after the last change, and also on blur. The first save sends the suggested `prompt_id` and `prompt_text`. A "Saved" or "Saving…" status shows.
  - **Field keys:** morning `{intention, answer}`, evening `{went_well, answer}`.

- [ ] **Step 1:** Write the tests (mock `api.ts`):
  - `first save sends suggested prompt`
  - `typing autosaves after debounce`
  - `numeric habit shows target and saves value`
  - `evening tab has thought record link`
- [ ] **Step 2:** Run `npm test -- Today`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run `npm test`. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(frontend): Today page with morning/evening check-ins`.

### Task 13: Thought record page

**Files:**
- Create:
  - `frontend/src/pages/ThoughtRecord.tsx`
  - `frontend/src/components/DistortionPicker.tsx`
- Test: `frontend/src/pages/ThoughtRecord.test.tsx`

**Interfaces:**
- Produces: a form that walks through the 7 steps in the spec's order:
  1. Situation
  2. Automatic thought
  3. Emotions: add rows of name plus a 0–100 slider for "before"
  4. Thinking traps: `DistortionPicker`, toggle chips showing the name, with the description in a tooltip or an expandable line
  5. Evidence for / Evidence against
  6. Balanced thought
  7. Re-rate: an "after" slider for each emotion

  Every text field is a `DictationField`.
  - On a new record, "Save" posts it and then goes to `/thought/{id}`. On an existing record, the page autosaves like Today.
  - It reads `?date=` and `?entry=` from the URL.

- [ ] **Step 1:** Write the tests:
  - `saves minimal record` (with only the automatic thought filled in)
  - `selected distortions are sent as ids`
  - `after ratings appear only for added emotions`
- [ ] **Step 2:** Run `npm test -- ThoughtRecord`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run `npm test`. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(frontend): CBT thought record form`.

### Task 14: Habits page

**Files:**
- Create: `frontend/src/pages/Habits.tsx`
- Test: `frontend/src/pages/Habits.test.tsx`

**Interfaces:**
- Produces:
  - A list of habits showing streak 🔥N, this week's progress `done/goal`, and a 5-week completion grid of `/grid` cells in a CSS grid, with met, missed and before-start as three distinct styles.
  - A form to add or edit a habit. The fields that matter change with the choices: `target` and `unit` show only for numeric habits, and `per_week` only for weekly ones.
  - Archive and unarchive, and a "Show archived" toggle.
  - Delete, with an inline confirmation instead of `window.confirm`.

- [ ] **Step 1:** Write the tests:
  - `numeric fields appear only for numeric`
  - `weekly shows per-week`
  - `archive hides habit`
- [ ] **Step 2:** Run `npm test -- Habits`. Expected: FAIL.
- [ ] **Step 3:** Implement it.
- [ ] **Step 4:** Run `npm test`. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(frontend): habits management with streaks and grid`.

### Task 15: History, Insights, Export and Prompts pages

**Files:**
- Create:
  - `frontend/src/pages/History.tsx`
  - `frontend/src/pages/Insights.tsx`
  - `frontend/src/pages/Export.tsx`
  - `frontend/src/pages/Prompts.tsx` (add a `/prompts` route and nav item)
- Test: `frontend/src/pages/Export.test.tsx`

**Interfaces:**
- Produces:
  - **History:** a month calendar. Each day shows dots for morning, evening and thought records, plus the mood. Clicking a day opens `/?date=`. Below the calendar is a list of that month's thought records.
  - **Insights:** a date range (the last 30 days by default) and:
    - a mood line as an inline SVG, with morning and evening as two series
    - habit completion bars
    - a top thinking traps list
    - the average emotion shift before → after

    Follow the `dataviz` skill when building the charts.
  - **Export:**
    - start and end date inputs (the last 7 days by default)
    - preset buttons for "Last 7 days", "Last 30 days" and "This month"
    - "Download Markdown"
    - "Copy to clipboard" (fetch the text, then `navigator.clipboard.writeText`)
    - "Download JSON backup"
    - "Restore from JSON" (a file input → `POST /api/import/json`, then show the counts)
  - **Prompts:** lists the built-in prompts (read-only) and your own prompts, with add, deactivate and delete.

- [ ] **Step 1:** Write the tests:
  - `export copies markdown to clipboard` (mock the fetch and `navigator.clipboard`)
  - `preset last 7 days sets range` (fake date 2026-12-09 → start 2026-12-03, end 2026-12-09)
- [ ] **Step 2:** Run `npm test -- Export`. Expected: FAIL.
- [ ] **Step 3:** Implement all four pages.
- [ ] **Step 4:** Run `npm test && npm run build`. Expected: PASS.
- [ ] **Step 5:** Commit: `feat(frontend): history, insights, export, custom prompts`.

### Task 16: End-to-end test, single-process serving, docs

**Files:**
- Create:
  - `backend/tests/e2e_server.py`
  - `frontend/playwright.config.ts` (copy mequizme's, with port 8765)
  - `frontend/e2e/day.spec.ts`
  - `README.md`
  - `CLAUDE.md`
- Modify: `backend/app/main.py` to serve `frontend/dist` at `/`, with a fallback to `index.html` for any path that isn't under `/api`. Follow mequizme's `main.py`.

**Interfaces:**
- `e2e_server.py <port>` runs `create_app` against a temporary database and the real `content/`.
- `day.spec.ts` covers a full day:
  1. Create a numeric habit "Read", target 30, unit pages.
  2. On Today → Morning: pick mood 6 and fill in the intention and the prompt answer. Wait for "Saved".
  3. On Evening: pick mood 7, enter 20 for Read, fill in "went well", and open a thought record.
  4. Fill in the automatic thought, pick Catastrophizing, add the emotion "anxious" with before 80 and after 40, and save.
  5. On Export, today → today: the Markdown text contains the intention, `Read 20/30 pages ✗`, `Catastrophizing` and `anxious 80 → 40`.
- `README.md` covers how to run the app. For development: `cd backend && uv run fastapi dev app/main.py` and `cd frontend && npm run dev`. For one process: `npm run build` then `uv run journal`. It also covers tests and the phase roadmap.
- `CLAUDE.md` covers the structure, the commands, Global Constraints, and a pointer to the spec and to this plan.

- [ ] **Step 1:** Write `day.spec.ts` and `e2e_server.py`.
- [ ] **Step 2:** Run `cd frontend && npm run build && npx playwright install chromium && npm run e2e`. Expected: FAIL until static serving is added.
- [ ] **Step 3:** Add static serving and the fallback to `main.py`, then write the README and CLAUDE.md.
- [ ] **Step 4:** Run `npm run e2e` and `cd ../backend && uv run pytest`. Expected: everything passes.
- [ ] **Step 5:** Check by hand: `uv run journal` → open http://127.0.0.1:8000 in Chrome → dictate into the morning intention and confirm the text is added to what's already there.
- [ ] **Step 6:** Commit: `test: end-to-end day flow; serve built frontend; docs`.
