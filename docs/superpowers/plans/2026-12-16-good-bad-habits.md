# Good and Bad Habits Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Habits can be good or bad (a ticked bad habit is a slip, a numeric bad target is a limit), number habits may have no target (tracking only), and each habit has a color from named swatches, on web and Android.

**Architecture:** Two new synced habit columns, `polarity` and `color`. The pure rules in `core/habits.py` (ported to `core/Habits.kt`, checked by `fixtures/habits.json`) learn polarity and "no goal"; the API, insights, export and both UIs read them. One column migration per side (SQLite `user_version` 3, Room version 2).

**Tech Stack:** FastAPI + sqlite3 (Python, uv, pytest); React 18 + TS + Vite + Vitest; Kotlin + Compose + Room + Hilt (JUnit, instrumented Room tests).

**Spec:** `docs/superpowers/specs/2026-12-16-good-bad-habits-design.md`

## Global Constraints
- `polarity` ∈ `'good' | 'bad'`, NOT NULL, default `'good'`; editable.
- `color` ∈ `green, red, amber, blue, teal, purple, pink, slate` or NULL (NULL = polarity default: good → `green`, bad → `red`). Unknown names render as the polarity default.
- A Firestore habit doc missing `polarity` maps to `'good'`; missing `color` to NULL.
- Numeric `target` is optional for both polarities. Decimals allowed. No target ⇒ tracking only: no streak, no met, no rate.
- `per_week`: good 1–7, bad 0–6 (most slip days allowed per week).
- A slip never uses the "met"/done styling; checkbox state follows the stored value (`value >= 1`), never `met`.
- Copy: groups "Good habits" / "Bad habits" (good first, empty groups hidden); bad checkbox "Slipped"; streaks "N-day streak", "N clean days", "N clean weeks"; tracking only "N in the last 7 days" (with unit); numeric bad `/ limit 60 min`; form "Leave empty to just track", weekly bad "At most N slip days a week".
- Project rules (CLAUDE.md): dates are client-sent `YYYY-MM-DD`; write through `store.upsert`; remote rows via `sync._apply`; new synced columns in `mapping.COLUMNS`; Android writes via `JournalRepository`/`WriteRules`; rotation/streak code must match `fixtures/`; re-validate chart colors with the dataviz palette validator.

## Review Focus
1. **Old data:** an existing SQLite DB and an existing Room v1 DB must open with all habits `good`, no color, history intact → Task 3 `test_migrates_v2_db_adds_polarity_and_color`, Task 6 `migrate1To2KeepsHabits`.
2. **Old docs from the cloud:** a habit doc with no `polarity`/`color` applies as good/NULL on both sides → Task 3 `test_doc_without_polarity_is_good`, Task 6 `MappingTest.docWithoutPolarityIsGood`.
3. **Clearing a target by PATCH** (`{"target": null}`) turns a goal habit into tracking only and doesn't 422 → Task 3 `test_patch_clears_target`.
4. **Flipping polarity** keeps history and flips the default color only when `color` is NULL → Task 3 `test_patch_polarity_keeps_checkins`, Task 5 `habitColor` test.
5. **Export on a tracking-only or bad habit** must not crash (`value >= None`) and must not show a slip as ✓ → Task 4 export tests.

---

### Task 1: Pure habit rules (Python)

**Files:**
- Modify: `backend/app/core/habits.py`
- Test: `backend/tests/test_habits_core.py`

**Interfaces:**
- Produces:
  - `HabitSpec(kind, target, frequency, per_week, start_date, polarity: Literal["good","bad"] = "good")` (new field last, defaulted).
  - `has_goal(spec) -> bool` — false only for numeric with `target is None`.
  - `is_met(spec, value: float | None) -> bool` — "the day counts toward the goal": good boolean `value >= 1`; good numeric `value >= target`; bad boolean `value is None or value < 1`; bad numeric `(value or 0) <= target`; no goal → False.
  - `current_streak(spec, values, today) -> int | None` — None when `not has_goal(spec)`.
  - `week_progress(spec, values, today) -> tuple[int, int]` — good: (met days this week, goal) as today; bad: (slip days this week from max(monday, start), allowed) where allowed = `per_week` if weekly else 0; no goal: (0, 0).
  - `recent_total(values, today, days=7) -> float` — sum of values for the `days` dates ending at `today`.
  - `completion_grid` unchanged in shape (uses `is_met`).

- [ ] **Step 1: Write failing tests.** Helper `bad(kind="boolean", target=None, freq="daily", per_week=None, start="2026-12-01")`. Dates: 2026-12-14 is a Monday, 2026-12-16 a Wednesday.
```python
def test_bad_boolean_counts_clean_days_until_yesterday():
    assert current_streak(bad(), {"2026-12-05": 1.0}, "2026-12-10") == 4
def test_bad_slip_today_resets():
    assert current_streak(bad(), {"2026-12-10": 1.0}, "2026-12-10") == 0
def test_bad_zero_value_is_clean():
    assert current_streak(bad(), {"2026-12-09": 0.0, "2026-12-05": 1.0}, "2026-12-10") == 4
def test_bad_streak_stops_at_start():
    assert current_streak(bad(start="2026-12-07"), {}, "2026-12-10") == 3
def test_bad_numeric_limit_inclusive():
    s = bad("numeric", 60.0)
    assert is_met(s, None) and is_met(s, 60.0) and not is_met(s, 60.5)
    assert current_streak(s, {"2026-12-09": 60.0, "2026-12-08": 61.0}, "2026-12-10") == 1
def test_bad_weekly_skips_current_week_until_over():
    s = bad(freq="weekly", per_week=1, start="2026-11-23")
    v = {"2026-12-08": 1.0, "2026-12-01": 1.0, "2026-12-02": 1.0}
    assert current_streak(s, v, "2026-12-16") == 1
def test_bad_weekly_current_week_over_allowance_is_zero():
    s = bad(freq="weekly", per_week=1, start="2026-11-23")
    assert current_streak(s, {"2026-12-14": 1.0, "2026-12-15": 1.0}, "2026-12-16") == 0
def test_bad_week_progress_counts_slips():
    assert week_progress(bad(freq="weekly", per_week=1), {"2026-12-14": 1.0}, "2026-12-16") == (1, 1)
    assert week_progress(bad(), {"2026-12-15": 1.0}, "2026-12-16") == (1, 0)
def test_tracking_only_has_no_goal():
    s = HabitSpec("numeric", None, "daily", None, "2026-12-01")
    assert not has_goal(s) and not is_met(s, 99.0)
    assert current_streak(s, {"2026-12-09": 3.0}, "2026-12-10") is None
    assert week_progress(s, {}, "2026-12-10") == (0, 0)
def test_recent_total_last_7_days():
    assert recent_total({"2026-12-03": 5.0, "2026-12-04": 2.0, "2026-12-10": 1.5}, "2026-12-10") == 3.5
```
- [ ] **Step 2: Run** `cd backend && uv run pytest tests/test_habits_core.py -q` — new tests FAIL (ImportError / TypeError).
- [ ] **Step 3: Implement** in `habits.py`. Daily bad: `0` if today is a slip, else count `is_met` days from yesterday back to `start`. Weekly bad: slips in a week only count days `>= start`; current week → 0 if its slips so far > allowed, else skipped; then count back full weeks (while `week + 6 days >= start`) whose slips ≤ allowed. Update the module docstring with the bad rules.
- [ ] **Step 4: Run** `uv run pytest -q` — all pass (good-habit tests unchanged).
- [ ] **Step 5: Commit** `feat(habits): bad habits, tracking-only numeric habits in core rules`.

### Task 2: Fixtures and the Kotlin port

**Files:**
- Modify: `scripts/gen_mobile_fixtures.py` (`_habits`), regenerate `fixtures/habits.json`
- Modify: `android/app/src/main/kotlin/com/ultimatejournal/app/core/Habits.kt`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/core/HabitsTest.kt`, `backend/tests/test_mobile_fixtures.py` (existing staleness check)

**Interfaces:**
- Consumes: Task 1 functions.
- Produces (Kotlin): `HabitSpec(..., polarity: String = "good")`; `Habits.hasGoal(spec): Boolean`; `Habits.isMet`; `Habits.currentStreak(...): Int?`; `Habits.weekProgress(...)`; `Habits.recentTotal(values: Map<String, Double>, today: String, days: Int = 7): Double` — same semantics as Python.

- [ ] **Step 1:** In `_habits`, loop `polarity in ("good", "bad")` around the existing loops; numeric target is `None` in ~1 of 5 cases; bad weekly `per_week = rng.randint(0, 6)`. Each case adds `"polarity"` to `spec` and `"total7": recent_total(...)`; `"streak"` may be `null`. Also append hand-written edge cases: slip today, value exactly at the limit, no values at all, a slip before `startDate`. Regenerate: `cd backend && uv run python ../scripts/gen_mobile_fixtures.py`.
- [ ] **Step 2:** Extend `HabitsTest` to read `polarity` (default `"good"`), compare `streak` as `Int?`, and assert `total7`. Run `cd android && JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew testDebugUnitTest --tests '*HabitsTest*'` — FAIL.
- [ ] **Step 3:** Port Task 1 into `Habits.kt` (same structure as the Python; keep the "Exact port" comment true).
- [ ] **Step 4:** Run the Gradle command again and `cd backend && uv run pytest tests/test_mobile_fixtures.py -q` — both PASS. Fix call sites that now get `Int?` from `currentStreak` only as far as compiling (`JournalRepository` passes it through; full handling is Task 6). `./gradlew --stop`.
- [ ] **Step 5: Commit** `feat(android): port bad and tracking-only habit rules; fixtures`.

### Task 3: Backend storage, sync mapping and habits API

**Files:**
- Modify: `backend/app/core/db.py`, `backend/app/cloud/mapping.py`, `backend/app/api/habits.py`, `docs/sync.md` (habits table: `polarity`, `color`), regenerate `fixtures/mapping.json`
- Test: `backend/tests/test_db.py`, `backend/tests/test_mapping.py`, `backend/tests/test_habits_api.py`

**Interfaces:**
- Consumes: Task 1 (`HabitSpec(polarity=…)`, `recent_total`, `current_streak -> int | None`).
- Produces:
  - `SWATCHES: tuple[str, ...] = ("green","red","amber","blue","teal","purple","pink","slate")` in `app/core/habits.py`.
  - `habits` columns `polarity TEXT NOT NULL DEFAULT 'good' CHECK (polarity IN ('good','bad'))`, `color TEXT`; `SCHEMA_VERSION = 3`.
  - `mapping.COLUMNS["habits"]` gains `"polarity": "good", "color": None`.
  - `HabitIn`: `polarity: Literal["good","bad"] = "good"`, `color: Literal[*SWATCHES] | None = None`, numeric `target` optional, `per_week: int | None = Field(None, ge=0, le=7)` with validator (good weekly 1–7, bad weekly 0–6). `HabitPatch` gains `polarity`, `color`.
  - Habit view (GET/POST/PATCH/PUT check-in) adds `polarity`, `color`, `has_goal: bool`, `total_7d: float`; `streak: int | None`.

- [ ] **Step 1: Failing tests.**
  - `test_db.py::test_migrates_v2_db_adds_polarity_and_color` — build a DB with the old habits DDL (copy of the v2 `CREATE TABLE habits` without the new columns) and `user_version = 2`, insert one habit, run `Database.init()`; assert `user_version == 3`, the row has `polarity == "good"`, `color is None`. Also `init()` twice on a new DB doesn't fail.
  - `test_mapping.py::test_doc_without_polarity_is_good` — `from_doc("habits", doc_without_polarity_or_color)` gives `polarity == "good"`, `color is None`; `to_doc` round-trips `polarity`/`color`.
  - `test_habits_api.py`: `test_create_bad_numeric_without_target` (POST `kind="numeric", polarity="bad"`, no target → 200, `has_goal is False`, `streak is None`); `test_bad_weekly_allows_zero` (per_week 0 → 200; good per_week 0 → 422); `test_unknown_color_rejected` (422); `test_patch_clears_target` (PATCH `{"target": null}` on a numeric habit with target 30 → 200, `target is None`); `test_patch_polarity_keeps_checkins` (check-in, flip to bad, `value_today` unchanged, `met_today` inverted); `test_view_total_7d` (check-ins 2 and 3 within the week → `total_7d == 5`).
- [ ] **Step 2: Run** `cd backend && uv run pytest tests/test_db.py tests/test_mapping.py tests/test_habits_api.py -q` — new tests FAIL.
- [ ] **Step 3: Implement.** In `db.init()`, after `executescript`, if `user_version < 3` and `PRAGMA table_info(habits)` lacks a column, `ALTER TABLE habits ADD COLUMN …` (polarity with the default and CHECK, color nullable); then set `user_version`. New columns also in the `CREATE TABLE habits` DDL. Add both to `_EDITABLE`. Update `_spec` to pass polarity. Regenerate fixtures (`gen_mobile_fixtures.py`). Add the two rows to the habits table in `docs/sync.md`.
- [ ] **Step 4: Run** `uv run pytest -q` — all pass (including the existing `mapping.COLUMNS` vs schema test and the fixtures staleness test).
- [ ] **Step 5: Commit** `feat(habits): polarity and color columns, migration, API`.

### Task 4: Insights and Markdown export

**Files:**
- Modify: `backend/app/core/insights.py`, `backend/app/api/insights.py`, `backend/app/core/export.py`
- Test: `backend/tests/test_insights.py`, `backend/tests/test_export.py`

**Interfaces:**
- Consumes: Task 1 rules, Task 3 columns.
- Produces: insights response `habits[]` items gain `polarity`, `color` (goal habits only); new `habit_totals: [{habit_id, name, unit, color, polarity, total}]` for tracking-only habits over the range.

- [ ] **Step 1: Failing tests.**
  - `test_insights.py::test_bad_daily_rate_counts_clean_days` — bad boolean daily, start 2026-11-01, slips 2026-12-03 and 2026-12-05, range 2026-12-01..2026-12-10 → `habit_rate == (8, 10)`.
  - `test_bad_weekly_rate_counts_clean_weeks` — bad weekly per_week 1, range 2026-11-30..2026-12-13 (two weeks), slips 12-01, 12-02 (week 1) and 12-08 (week 2) → `(1, 2)`.
  - `test_tracking_only_goes_to_totals` (API) — numeric no target with check-ins 2.0 and 3.5 in range → absent from `habits`, present in `habit_totals` with `total == 5.5`.
  - `test_export.py`: bad boolean value 1 → line `- Snacking: slipped`; bad boolean value 0 on a day with no other content → no `### Habits` heading; bad numeric target 60 unit `min`: 45 → `- Screen time 45/60 min (limit) ✓`, 61 → `… 61/60 min (limit) ✗`; numeric no target unit `reps`: `- Push-ups 30 reps`. Existing good-habit lines unchanged.
- [ ] **Step 2: Run** `uv run pytest tests/test_insights.py tests/test_export.py -q` — FAIL.
- [ ] **Step 3: Implement.** `habit_rate` for bad: daily = clean days / days; weekly = weeks (touched by the range) whose slips in range ≤ `per_week` / weeks. `_habit_item` returns `str | None` (None = clean bad boolean); callers drop None and skip an empty heading. User text still goes through `inline()`.
- [ ] **Step 4: Run** `uv run pytest -q` — all pass.
- [ ] **Step 5: Commit** `feat(habits): bad habits and tracking totals in insights and export`.

### Task 5: Web UI

**Files:**
- Modify: `frontend/src/types.ts`, `frontend/src/components/HabitCheck.tsx`, `frontend/src/pages/Today.tsx`, `frontend/src/pages/Habits.tsx`, `frontend/src/pages/Insights.tsx`, `frontend/src/components/MoodChart.tsx` (`Bars` accepts a per-row color), `frontend/src/styles.css`
- Create: `frontend/src/lib/habitColor.ts` (+ `habitColor.test.ts`)
- Test: `frontend/src/pages/Habits.test.tsx`, `frontend/src/pages/Today.test.tsx`

**Interfaces:**
- Consumes: Task 3/4 API fields.
- Produces: `SWATCHES` (same order as backend); `habitColor(h: {polarity, color}): Swatch`; CSS vars `--habit-<name>` in `:root` (dawn) and `[data-light="dusk"]`.

- [ ] **Step 1: Choose and validate swatches.** Invoke the `dataviz` skill and run its palette validator on the eight swatches against `--surface` dawn `#f8fafb` and dusk `#262c4f` (they color Insights bars and row stripes). Adjust until it passes; note the result in a comment above the vars, like the existing chart colors.
- [ ] **Step 2: Failing tests.**
  - `habitColor.test.ts`: `{polarity:"good",color:null}` → `"green"`; bad/null → `"red"`; bad/`"blue"` → `"blue"`; good/`"neon"` → `"green"`.
  - `Today.test.tsx`: renders "Good habits" then "Bad habits" headings; with no bad habits the "Bad habits" heading is absent; a bad boolean with `value_today: 1, met_today: false` shows a **checked** "Slipped" checkbox and no "Goal met" ✓; bad numeric shows `/ limit 60 min`; streak text `5 clean days`; tracking-only shows `12 reps in the last 7 days` and no target text.
  - `Habits.test.tsx`: creating with "Bad" + numeric + empty limit posts `{polarity:"bad", kind:"numeric", target:null, …}`; target label reads "Limit" for bad; weekly bad shows "At most N slip days a week" with 0 available; clicking the blue swatch posts `color:"blue"`, "Default" posts `color:null`; list shows the two groups.
- [ ] **Step 3: Run** `cd frontend && npm test` — new tests FAIL.
- [ ] **Step 4: Implement.** Types: `polarity`, `color`, `has_goal`, `total_7d`, `streak: number | null`; `HabitIn` gets `polarity`, `color`, `target: number | null`. `HabitCheck`: checkbox `checked = (value_today ?? 0) >= 1`; `met` class/✓ only for good; stripe via `style={{"--habit": \`var(--habit-${habitColor(h)})\`}}`. `goalText` handles bad and no-target. Form: Good/Bad radio (editable when editing), swatch buttons (`aria-pressed`, `aria-label` = name) plus "Default". Insights: bars use the habit color; a "Totals" list for `habit_totals`.
- [ ] **Step 5: Run** `npm test && npm run build && npm run e2e` — all pass.
- [ ] **Step 6: Commit** `feat(web): good and bad habit groups, colors, tracking-only habits`.

### Task 6: Android data layer

**Files:**
- Modify: `android/app/src/main/kotlin/com/ultimatejournal/app/data/Entities.kt` (`HabitEntity`), `data/JournalDatabase.kt` (version 2, `MIGRATION_1_2`), `di/DatabaseModule.kt` (`.addMigrations`), `data/Schema.kt` (habits columns), `data/JournalRepository.kt` (`HabitRow`)
- Generated: `android/app/schemas/.../2.json`
- Test: `android/app/src/androidTest/.../data/MigrationTest.kt`, `android/app/src/test/.../sync/MappingTest.kt`, `data/SchemaTest.kt` (existing, reads `fixtures/mapping.json`)

**Interfaces:**
- Consumes: Task 2 `Habits`, Task 3 `fixtures/mapping.json`.
- Produces: `HabitEntity.polarity: String = "good"`, `HabitEntity.color: String? = null`; `HabitRow(habit, value: Double?, streak: Int?, week: Pair<Int, Int>, total7: Double)`.

- [ ] **Step 1: Failing tests.** `MappingTest.docWithoutPolarityIsGood` (doc lacking both fields → row `polarity == "good"`, `color == null`). `MigrationTest.migrate1To2KeepsHabits`: create v1 with `MigrationTestHelper`, insert a habit, `runMigrationsAndValidate(NAME, 2, true, MIGRATION_1_2)`, assert the row's polarity `good`, color null. Run `./gradlew testDebugUnitTest` — FAIL (SchemaTest and MappingTest).
- [ ] **Step 2: Implement.** Migration SQL: `ALTER TABLE habits ADD COLUMN polarity TEXT NOT NULL DEFAULT 'good'` and `ADD COLUMN color TEXT`. Entity defaults must match (`@ColumnInfo(defaultValue = "good")`). Repository builds `HabitSpec(..., h.polarity)` and `total7 = Habits.recentTotal(values, date)`.
- [ ] **Step 3: Run** `./gradlew testDebugUnitTest` (PASS), then `./gradlew connectedDebugAndroidTest` (PASS) **on an emulator, not the user's phone**: Gradle uninstalls the app after instrumented tests, which would delete the phone's journal (including unsynced edits). Use the phone only if the user says so. `./gradlew --stop`.
- [ ] **Step 4: Commit** `feat(android): polarity and color columns, Room migration 1→2`.

### Task 7: Android Today UI

**Files:**
- Modify: `android/app/src/main/kotlin/com/ultimatejournal/app/ui/today/TodayScreen.kt` (`Habits`), `ui/today/TodayLogic.kt` (`habitLabel`), `ui/theme/Color.kt` (swatches)
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/ui/theme/HabitColors.kt`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/ui/today/TodayLogicTest.kt`

**Interfaces:**
- Consumes: Task 6 `HabitRow`; Task 5 swatch values (copy the validated dawn/dusk hex values from `styles.css`).
- Produces: `HabitColors.resolve(polarity: String, color: String?): String`; `HabitColors.of(name: String, dusk: Boolean): Color`; `TodayLogic.groups(rows): Pair<List<HabitRow>, List<HabitRow>>` (good, bad; order kept).

- [ ] **Step 1: Failing tests** in `TodayLogicTest`: `habitLabel` → good daily `"3-day streak"`; bad daily `"5 clean days"`; bad weekly `"2 clean weeks"`; bad numeric value 45 target 60 unit min → `"45 / limit 60 min"`; tracking-only total7 12 unit reps → `"12 reps in the last 7 days"`; `groups` splits and keeps order; `HabitColors.resolve("bad", null) == "red"`, `resolve("good", "neon") == "green"`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*TodayLogicTest*'` — FAIL.
- [ ] **Step 3: Implement.** Two sections "Good habits" / "Bad habits" (hide empty). Each row gets a 4dp color stripe (`HabitColors.of(resolve(...), dusk = slot == EVENING)`). Bad boolean: `Checkbox` checked = `(value ?: 0.0) >= 1.0`, followed by text "Slipped"; colors use the habit color, not the theme's success color. Numeric steppers unchanged.
- [ ] **Step 4: Run** `./gradlew testDebugUnitTest assembleDebug` — PASS. `./gradlew --stop`.
- [ ] **Step 5: Commit** `feat(android): good and bad habit groups and colors on Today`.

### Task 8: End-to-end check on the user's devices

- [ ] **Step 1:** Run every suite: `cd backend && uv run pytest -q`; `cd frontend && npm test && npm run build && npm run e2e`; Android `./gradlew testDebugUnitTest` then `--stop`. All pass.
- [ ] **Step 2:** Restart the web app (`JOURNAL_PORT=8010 uv run journal`; the running one must be stopped first to pick up the migration), install the new phone build with `adb install -r --user 0 app/build/outputs/apk/debug/app-debug.apk` (keeps data).
- [ ] **Step 3:** With the user's OK (these are real habits in their synced journal; archive them afterward if they don't want them), in the web app create one bad boolean, one bad numeric with a limit and one tracking-only habit with a custom color; Sync now; check on the phone that they appear in the right groups and colors, tick "Slipped" on the phone, sync, and see the web streak drop to 0. Check `adb logcat -b crash` is empty for the app.
- [ ] **Step 4:** Report results to the user; don't push.
