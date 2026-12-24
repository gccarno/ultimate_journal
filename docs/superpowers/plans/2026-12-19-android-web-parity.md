# Plan: bring the web app's features to the Android app

## Context
The Phase 3 spec (`docs/superpowers/specs/2026-12-12-phase3-android-design.md`) scoped Android to capture only
("Scope B"). These were listed as non-goals: habit create/edit/archive, custom prompt editing, history/calendar,
insights, export, JSON backup/restore. The user now wants to manage habits and prompts from the phone, and wants
the rest of the web app's features planned for the phone too.

**What Android is missing, compared with the web app**
| Web page | Web features | Android today |
|---|---|---|
| Habits | add, edit (name, good/bad, target/limit, unit, frequency, per-week, color), archive/unarchive, show archived, delete with confirm, streak and week stats, a 5-week grid | check-offs on Today only; the one habit write it makes is moving `start_date` back on a back-filled check-in |
| Prompts | add a custom prompt (text, slot, technique), pause/resume, delete, browse built-ins by slot | none (it only uses active custom prompts for rotation) |
| History | month calendar with morning/evening/thought dots and mood, tap a day to open it, the month's thought records | Today's day arrows (one day at a time); a thought-record list covering 30 days |
| Insights | 7/30/90-day range, mood chart, habit goals met, totals for tracked habits, top thinking traps, emotion shift | none |
| Export | Markdown for an AI (copy or download, with presets and a date range), JSON backup, JSON restore | none |

Already shared, so no sync work is needed: `SyncEngine` pushes dirty rows from every table, `habits` and
`prompts` included, and `pendingCount` already counts them. Every new write only has to go through
`JournalRepository` → `WriteRules` (fresh `updated_at`, `dirty = true`, `device = "android"`, soft delete only).

## Approach: five slices, each one shippable on its own
The order is what was asked for first (habits, prompts), then by how useful each is on a phone.
Each slice: write tests first (TDD), run `testDebugUnitTest`, then commit.

### Slice 1: Habit management (requested)
- **WriteRules** (`android/.../data/WriteRules.kt`): add `newHabit(input, today, now, newId)`,
  `editHabit(existing, patch, now)` and `deleteRow`-style soft delete. Port the checks from `HabitIn._combined`
  in `backend/app/api/habits.py`: name required; a good habit's target > 0, a bad habit's limit ≥ 0; weekly
  `per_week` is 1–7 for good and 0–6 for bad. `kind` never changes after creation. A stored unknown color is kept
  unless the user picks a new one (matches `patch_habit`). `created_at` is preserved.
- **JournalRepository**: `allHabits(includeArchived)` flow with the same stats `day()` builds (reuse the
  `HabitRow` construction, factored into one helper), `createHabit`, `updateHabit`, `setArchived`, `deleteHabit`.
  Each emits `_localEdits`.
- **DAO** (`JournalDao.kt`): `habits(includeArchived)` flow ordered `sort, name` like the web.
- **Grid**: port `completion_grid` from `backend/app/core/habits.py` to `core/Habits.kt`. Add grid cases to
  `scripts/gen_mobile_fixtures.py` → `fixtures/habits.json`, and checks in `backend/tests/test_mobile_fixtures.py`
  and `HabitsTest.kt` (CLAUDE.md: streak code must match the fixtures).
- **UI**: new `ui/habits/` with `HabitsScreen` (good and bad groups; per-habit card showing goal text, streak/clean
  and week stats, a 35-cell grid, Edit / Archive / Delete with a confirm dialog; a "Show archived" switch; FAB to add)
  and `HabitEditorScreen` (the same fields as the web `HabitForm`: polarity radio, kind radio disabled when editing,
  target/limit + unit, frequency, per-week dropdown, color swatches from `HabitColors` + Default). Logic that
  formats text (goal text, the per-week options, form validation) goes in `HabitLogic.kt` so it gets unit tests,
  the same way `TodayLogic`/`ThoughtLogic` do now.
- Today screen: a "Manage habits" link under the habit list, plus an empty-state "Add your first habit".

### Slice 2: Prompt management (requested)
- **WriteRules**: `newPrompt(text, slot, technique)`, `editPrompt(existing, text?, active?)`, soft delete. Built-in
  ids (from `ContentRepository.prompts`) are refused, like `_guard` in `backend/app/api/prompts.py`.
- **DAO**: `customPrompts()` flow (not deleted, both slots).
- **UI** `ui/prompts/PromptsScreen`: add a prompt (text with `DictationField`, slot, technique from the same 8
  techniques the web lists); "Your prompts" with Edit text, Pause/Resume, Delete (confirm); collapsible built-in
  morning/evening lists (read-only).
- **Editing prompt text**: the API already accepts a text change (`PromptPatch.text`), but the web page has no
  control for it. Add the same Edit control to `frontend/src/pages/Prompts.tsx` (+ a test) so both apps can do it.
  Entries keep their pinned `prompt_text`, so editing a prompt never rewrites past entries.

### Slice 3: History (done 2026-12-23)
*As built:* the History tab (`ui/history/`, logic in `HistoryLogic.kt`) asks Today to open a day through state held
in the nav graph rather than a route argument, so Today keeps its tab state; future days can't be tapped. The
30-day thought-record list stays under More.
- DAO: entries and thought records between two dates (flows).
- `ui/history/HistoryScreen`: a month grid (Monday first) with morning/evening/thought dots and the day's mood
  (evening, else morning), ‹ › month nav, future days dimmed. Tapping a day opens Today on that date: add an
  optional `date` arg to the Today route and `TodayViewModel` (still never past today). Below the grid, the month's
  thought records, which open the editor. The existing 30-day `ThoughtListScreen` stays reachable from Today.

### Slice 4: Insights
- Port `backend/app/core/insights.py` (`mood_series`, `habit_rate`, `top_distortions`, `emotion_shift`) to
  `core/Insights.kt`. Add fixtures for them (`fixtures/insights.json`, generated by the same script) so phone
  and web report the same numbers.
- `ui/insights/InsightsScreen`: 7/30/90 range chips; mood line chart (morning/evening) drawn with Compose
  `Canvas`; horizontal bars for habit goals met (in the habit's color), totals for tracked habits, top thinking
  traps; the emotion-shift tile. Use the chart colors already validated in `frontend/src/styles.css` (dawn and
  dusk); run the dataviz validator again if any color changes.

### Slice 5: Export
- Port `backend/app/core/export.py` `render_markdown` to `core/Export.kt` (user text quoted with `> `, as
  CLAUDE.md requires). Add a golden fixture: the Python output for a seeded dataset must equal the Kotlin output.
- `ui/export/ExportScreen`: presets + a date range picker; "Share" (Android share sheet, `text/plain`) and "Copy".
- JSON backup/restore: **left out for now**. Cloud sync already keeps a second copy, and a restore on the phone
  would need its own merge rules. Easy to add later through `ACTION_CREATE_DOCUMENT` if wanted.

### Navigation (done in Slice 1, extended in each later slice)
Today's top bar holds only the Thoughts and Settings icons today. Replace them with a Material 3 bottom
`NavigationBar`: **Today · Habits · History · Insights · More** (More = Prompts, Thought records, Export,
Settings). Routes go in `ui/navigation/JournalNavGraph.kt`, and each slice adds its own entry.

### Docs
Update the Phase 3 spec's Non-goals, `android/README.md` (screens list), and the CLAUDE.md Android layout line
(new `ui/` packages; insights/export ports must match `fixtures/`). Write each slice as its own plan in
`docs/superpowers/plans/` when we start it, as the earlier phases did.

## Critical files
- `android/app/src/main/kotlin/com/ultimatejournal/app/data/{WriteRules,JournalRepository,JournalDao}.kt`
- `android/app/src/main/kotlin/com/ultimatejournal/app/core/{Habits,Insights,Export}.kt`
- `android/app/src/main/kotlin/com/ultimatejournal/app/ui/{habits,prompts,history,insights,export}/`, `ui/navigation/JournalNavGraph.kt`
- `scripts/gen_mobile_fixtures.py`, `fixtures/*.json`, `backend/tests/test_mobile_fixtures.py`
- `frontend/src/pages/Prompts.tsx` (prompt text editing)

To reuse: `HabitColors.resolve/of`, `DictationField`, `ContentRepository` (built-in prompts and thinking traps),
`Habits.currentStreak/weekProgress/recentTotal`, `Dates.shift`, the `*Logic.kt` pattern for testable UI logic.

## Verification
- Per slice: `cd android && JAVA_HOME=".../jbr" ./gradlew testDebugUnitTest`, then `./gradlew --stop`. Tests cover
  the WriteRules checks, the soft delete, `created_at` kept on edit, and refusing built-in prompts. Fixture tests for grid/insights/export.
- `cd backend && uv run pytest` (the fixtures still match Python); `cd frontend && npm test` (Prompts edit).
- On the emulator (`connectedDebugAndroidTest` plus a manual pass): create a bad weekly habit with a color on the
  phone → Sync now → it shows on the web Habits page with the same streak; edit and archive it on the web → sync →
  the phone shows the change. The same round trip for a custom prompt (add on the phone, pause on the web), and a
  check that the paused prompt stops appearing in the phone's rotation. Insights and export for a fixed range should
  match the web.
