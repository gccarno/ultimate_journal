# Phase 3 — Android Companion Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Kotlin Android app in `android/` that captures morning/evening entries, habit check-offs and thought records offline and syncs them through the existing Firestore project by the rules in `docs/sync.md`.

**Architecture:** Room is the store of record; every edit is stamped and marked dirty by one repository. Pure Kotlin ports of rotation and habit logic are checked against fixtures generated from the Python code. A `SyncEngine` mirrors `backend/app/cloud/sync.py` over two interfaces — `LocalStore` (raw-SQL over Room, row = `Map<String, Any?>` keyed by snake_case column) and `RemoteStore` (Firestore SDK, one transaction per doc) — so the merge is JVM-tested against fakes, and the real `LocalStore` is checked against the same contract on the emulator.

**Tech Stack:** Kotlin 2.0.21, AGP 8.13.2, Gradle 8.13, Compose BOM 2025.06.01 + Material 3, Room 2.6.1, Hilt 2.51.1, KSP, WorkManager, Firebase BOM 33.7.0 (Auth, Firestore), Credential Manager + Google ID, kotlinx-serialization; Python (uv) for fixtures.

**Spec:** `docs/superpowers/specs/2026-12-12-phase3-android-design.md` (parent: `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`; contract: `docs/sync.md`).

## Global Constraints
- Package / applicationId `com.ultimatejournal.app`; app name "Ultimate Journal"; minSdk 26, compileSdk 35, targetSdk 35, jvmTarget 17.
- Versions copied from StudyDeck `gradle/libs.versions.toml` (`C:\Users\gccar\Documents\note_card_app\note_card_app`): kotlin 2.0.21, agp 8.13.2, composeBom 2025.06.01, room 2.6.1, hilt 2.51.1, hiltNavigationCompose 1.2.0, navigationCompose 2.9.0, lifecycle 2.8.7, coroutines 1.9.0, ksp 2.0.21-1.0.28, activityCompose 1.9.3, kotlinxSerialization 1.7.3, firebaseBom 33.7.0, google-services plugin 4.4.2. Added: work-runtime-ktx 2.10.0, androidx.credentials 1.3.0 (+ credentials-play-services-auth 1.3.0), googleid 1.1.1, kotlinx-coroutines-play-services 1.9.0, junit 4.13.2, room-testing 2.6.1.
- Gradle command (from `android/`, Git Bash): `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew <task>`; below written `GW <task>`. `gradle.properties` sets `org.gradle.jvmargs=-Xmx2048m` (this laptop ran low on memory this week).
- No new installs. Emulator: existing AVD `Medium_Phone_API_36.1` (Google Play image), SDK at `%LOCALAPPDATA%\Android\Sdk`.
- Timestamps: `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` UTC via a fixed `DateTimeFormatter`; never `Instant.toString()`. Dates are local `YYYY-MM-DD`.
- Every local write sets `updated_at` (fresh), `device = "android"`, `dirty = 1`, `deleted = 0`; never hard-delete; ids: entries `{date}_{slot}`, check-ins `{habitId}_{date}`, else UUID v4.
- Entry `fields` keys: morning `intention`, `answer`; evening `went_well`, `answer` (the web's keys, verbatim).
- Sync: push all collections then pull all, order `habits, prompts, entries, checkins, thoughtRecords`; later `updatedAt` wins, tie keeps local; clear dirty only `WHERE id=? AND updated_at=?`; pull `syncedAt >= cursor`; `syncedAt = FieldValue.serverTimestamp()`; never delete docs; Firestore cache memory-only.
- Never commit `android/app/google-services.json`, `infra/terraform.tfvars`, `infra/*.tfstate*`, `backend/.env`. Never `terraform apply` without the user's approval of the plan.
- Commit trailers: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and `Claude-Session: https://claude.ai/code/session_01WDyY5BRxiRAsQH9XZSgLwX`.

## Review Focus
1. Entry saved when the phone's clock or timezone puts "today" on a different date than the web — dates come only from the device's local date (`LocalDate.now()`), never from UTC; test in Task 3 (`Dates.today` with a non-UTC zone at 23:30).
2. A Firestore doc whose numbers come back as `Long` (`mood`, `perWeek`, `sort`) or whose `target`/`value` is a whole `Long` — mapping must coerce, not crash or skip; test in Task 5 (`fromDoc coerces longs and doubles`).
3. A pull page larger than one query result (many docs share a `syncedAt` after a bulk web push) — the `>=` cursor re-reads the boundary doc and re-applying is a no-op; test in Task 5 (`pull with equal syncedAt is idempotent`).
4. Back-filled check-in before the habit's `start_date` while the web edits that habit — the habit write is a normal dirty row, so the later `updatedAt` wins; test in Task 4 (`checkin before start moves start_date`) + Task 5 (`habit edited on both sides`).
5. Sign-out then sign-in as another Google account — cursors cleared, everything re-pushed; test in Task 5 (`account switch clears cursors and marks dirty`).

---

### Task 1: Shared fixtures and field-key docs fix (Python)

**Files:**
- Create: `scripts/gen_mobile_fixtures.py`, `fixtures/rotation.json`, `fixtures/habits.json`, `fixtures/mapping.json`
- Create: `backend/tests/test_mobile_fixtures.py`
- Modify: `docs/sync.md:41` and `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md:60` (`wentWell` → `went_well`)

**Interfaces:**
- Produces: `gen_mobile_fixtures.build() -> dict[str, object]` (filename → JSON value) and `main()` writing `fixtures/*.json` with `json.dumps(v, indent=1, sort_keys=True) + "\n"`.
- `rotation.json`: list of `{"date", "candidates": [promptId...], "lastUsed": {promptId: date}, "expected": promptId|null}`.
- `habits.json`: list of `{"spec": {"kind","target","frequency","perWeek","startDate"}, "values": {date: float}, "today", "streak": int, "week": [done, goal], "metValue": float|null, "met": bool}`.
- `mapping.json`: `{"order": [tables in sync ORDER], "collections": {table: coll}, "columns": {table: {col: default | "__required__"}}, "bools": [...], "floats": [...], "arrays": [...]}`.

- [ ] **Step 1: Write the failing test** `backend/tests/test_mobile_fixtures.py`

```python
def test_fixtures_are_fresh():
    built = gen_mobile_fixtures.build()
    for name, value in built.items():
        on_disk = (ROOT / "fixtures" / name).read_text(encoding="utf-8")
        assert on_disk == json.dumps(value, indent=1, sort_keys=True) + "\n", f"{name} is stale: run scripts/gen_mobile_fixtures.py"

def test_fixture_coverage():
    b = gen_mobile_fixtures.build()
    assert len(b["rotation.json"]) >= 60 and any(c["expected"] is None for c in b["rotation.json"])
    kinds = {(c["spec"]["kind"], c["spec"]["frequency"]) for c in b["habits.json"]}
    assert kinds == {("boolean","daily"),("boolean","weekly"),("numeric","daily"),("numeric","weekly")}
    assert len(b["habits.json"]) >= 200
    assert b["mapping.json"]["order"] == ["habits", "prompts", "entries", "checkins", "thought_records"]
```
(Import the script via `importlib` from `ROOT / "scripts"`.)

- [ ] **Step 2: Run** `cd backend && uv run pytest tests/test_mobile_fixtures.py -q` — Expected: FAIL (module/file missing).

- [ ] **Step 3: Implement `scripts/gen_mobile_fixtures.py`.** Deterministic: `random.Random(20261212)`. Rotation: real built-in prompt ids from `content/prompts.json` per slot plus 2 synthetic custom ids, 30+ dates per slot across 2026, random `lastUsed` subsets (some empty), one empty-candidates case; `expected` from `app.core.rotation.pick_prompt`. Habits: for each kind×frequency ≥ 50 cases with random `target` (numeric 1–10), `perWeek` 1–7, `startDate` within 60 days before `today`, random sparse `values` (booleans 0/1, numerics 0–12, some dates before start), `streak`/`week` from `current_streak`/`week_progress`, `met` from `is_met(spec, metValue)` with `metValue` sometimes `null`. Mapping from `app.cloud.mapping` (`COLUMNS`, `COLLECTIONS`, `_BOOLS`, `_FLOATS`, `_ARRAYS`, `REQUIRED` → `"__required__"`) and `app.cloud.sync.ORDER`. Run with `cd backend && uv run python ../scripts/gen_mobile_fixtures.py`.

- [ ] **Step 4: Generate, fix the two docs, run** `cd backend && uv run pytest -q` — Expected: all pass (149 + 2).

- [ ] **Step 5: Commit** `feat: shared fixtures for the Android ports; fix went_well key in docs`

---

### Task 2: Android project skeleton

**Files:**
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/libs.versions.toml`, `android/gradle/wrapper/*`, `android/gradlew`, `android/gradlew.bat`, `android/app/build.gradle.kts`, `android/app/proguard-rules.pro`, `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/kotlin/com/ultimatejournal/app/{JournalApplication.kt,MainActivity.kt}`, `android/app/src/main/res/values/{strings.xml,themes.xml}`, `android/app/src/test/kotlin/com/ultimatejournal/app/SkeletonTest.kt`
- Modify: `.gitignore` (add `android/.gradle/`, `android/build/`, `android/app/build/`, `android/local.properties`, `android/.idea/`, `android/.kotlin/`)

**Interfaces:**
- Produces: Gradle task `copyContent` (Copy `../../content/*.json` → `build/generated/content/assets/`, registered as an assets source dir and a `preBuild` dependency), assets `prompts.json` and `distortions.json` at runtime; unit-test resources include `../../fixtures` (`sourceSets.test.resources.srcDir("../../fixtures")`) so tests load `rotation.json` etc. from the classpath; `room.schemaLocation = $projectDir/schemas`; `androidTest` assets include `schemas/` for `MigrationTestHelper`.
- `@HiltAndroidApp class JournalApplication`, `@AndroidEntryPoint class MainActivity`.

- [ ] **Step 1: Generate the wrapper.** Gradle 8.13 is cached: `"$(ls -d ~/.gradle/wrapper/dists/gradle-8.13-bin/*/gradle-8.13)/bin/gradle" wrapper --gradle-version 8.13` run in `android/` after writing an empty `settings.gradle.kts`.
- [ ] **Step 2: Write the build files** following StudyDeck's (`settings.gradle.kts`, root `build.gradle.kts`, `app/build.gradle.kts`) minus Sentry, richtext, coil and `play-services-auth`, plus the libraries in Global Constraints, `buildConfig = true`, and `copyContent`. Do not copy StudyDeck's trick of compiling `src/test/kotlin` into `androidTest`; here `androidTest` has its own sources.
- [ ] **Step 3: Write `SkeletonTest`:** `assets content is copied` — assert `File("build/generated/content/assets/prompts.json")` exists after build and parses to a non-empty JSON array; `fixtures on classpath` — `javaClass.getResource("/rotation.json")` is not null.
- [ ] **Step 4: Write google-services.json:** `cd backend && uv run python ../scripts/render_env.py` (now that `android/app` exists). Expected: `wrote android/app/google-services.json`; `git check-ignore android/app/google-services.json` prints the path.
- [ ] **Step 5: Run** `GW testDebugUnitTest assembleDebug` — Expected: BUILD SUCCESSFUL, `app/build/outputs/apk/debug/app-debug.apk` exists.
- [ ] **Step 6: Commit** `feat(android): project skeleton` (check `git status` shows no google-services.json, local.properties or build dirs).

---

### Task 3: Pure ports — timestamps, dates, rotation, habits

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/core/{Timestamps.kt,Dates.kt,Content.kt,Rotation.kt,Habits.kt}`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/core/{TimestampsTest.kt,DatesTest.kt,RotationTest.kt,HabitsTest.kt}`

**Interfaces (no Android imports in `core/`):**
- `object Timestamps { fun format(instant: Instant): String; fun now(clock: Clock = Clock.systemUTC()): String }`
- `object Dates { fun today(clock: Clock = Clock.systemDefaultZone()): String; fun shift(date: String, days: Long): String; fun defaultSlot(time: LocalTime): Slot }` — `Slot.MORNING` before 15:00 else `EVENING`.
- `enum class Slot(val key: String) { MORNING("morning"), EVENING("evening") }`
- `@Serializable data class Prompt(val id: String, val text: String, val slot: String, val technique: String, val builtin: Boolean = true)`; `@Serializable data class Distortion(val id: String, val name: String, val description: String, val example: String)`; `object ContentParser { fun prompts(json: String): List<Prompt>; fun distortions(json: String): List<Distortion> }`
- `object Rotation { fun pick(candidates: List<Prompt>, lastUsed: Map<String, String>, date: String): Prompt? }` — min by `(lastUsed[id] ?: "", sha256Hex("$date|$id"))`, lowercase hex.
- `data class HabitSpec(val kind: String, val target: Double?, val frequency: String, val perWeek: Int?, val startDate: String)`; `object Habits { fun isMet(spec, value: Double?): Boolean; fun currentStreak(spec, values: Map<String, Double>, today: String): Int; fun weekProgress(spec, values, today): Pair<Int, Int> }` — exact ports of `backend/app/core/habits.py` (ISO weeks Monday-start).

- [ ] **Step 1: Write the failing tests.**
  - `TimestampsTest`: `format(Instant.parse("2026-12-09T07:15:02Z")) == "2026-12-09T07:15:02.000Z"`; `format(Instant.parse("2026-12-09T07:15:02.123456Z")) == "2026-12-09T07:15:02.123Z"`.
  - `DatesTest`: `today(Clock.fixed(Instant.parse("2026-12-12T04:30:00Z"), ZoneId.of("America/New_York"))) == "2026-12-11"`; `shift("2026-03-01", -1) == "2026-02-28"`; `defaultSlot(LocalTime.of(14,59)) == MORNING`, `defaultSlot(LocalTime.of(15,0)) == EVENING`.
  - `RotationTest`: every case in `/rotation.json` → `Rotation.pick(candidates.map { Prompt(it, "t", "morning", "x") }, lastUsed, date)?.id == expected`.
  - `HabitsTest`: every case in `/habits.json` → streak, week (as `Pair`), and `isMet(spec, metValue) == met`.
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "com.ultimatejournal.app.core.*"` — Expected: FAIL (unresolved references).
- [ ] **Step 3: Implement the five files** to the signatures above.
- [ ] **Step 4: Run** the same command — Expected: PASS, with every fixture case exercised (assert the case count > 0 in each test).
- [ ] **Step 5: Commit** `feat(android): ports of rotation and habit logic checked against fixtures`

---

### Task 4: Room database, LocalStore and the write rules

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/data/{Entities.kt,JournalDao.kt,JournalDatabase.kt,LocalStore.kt,RoomLocalStore.kt,WriteRules.kt,JournalRepository.kt}`, `android/app/src/main/kotlin/com/ultimatejournal/app/di/DatabaseModule.kt`, `android/app/schemas/com.ultimatejournal.app.data.JournalDatabase/1.json` (generated)
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/data/{SchemaTest.kt,WriteRulesTest.kt}`, `android/app/src/androidTest/kotlin/com/ultimatejournal/app/data/{LocalStoreContractTest.kt,MigrationTest.kt}`

**Interfaces:**
- Entities (table names and snake_case column names exactly the backend's, via `@ColumnInfo(name=…)`): `EntryEntity`, `HabitEntity`, `CheckinEntity`, `ThoughtRecordEntity`, `PromptEntity`, each with `id` (PK), `created_at`, `updated_at`, `deleted: Boolean`, `dirty: Boolean`, `device`; plus `SyncMetaEntity(key PK, value)` table `sync_meta`. `fields`, `emotions`, `distortions` are JSON `String`s. Index on `checkins(habit_id, date)` and `entries(date)`.
- `JournalDao`: Flow queries for the UI — `entry(id): Flow<EntryEntity?>`, `activeHabits(): Flow<List<HabitEntity>>` (`deleted=0 AND archived=0`, order `sort, created_at`), `checkinsFor(habitIds, from, to): Flow<List<CheckinEntity>>`, `thoughtRecordsSince(date): Flow<List<ThoughtRecordEntity>>` (non-deleted, newest first), `thoughtRecord(id)`, `activeCustomPrompts(slot): List<PromptEntity>`, `lastUsed(slot): List<PromptUse>` (`SELECT prompt_id, MAX(date) … deleted=0 AND prompt_id IS NOT NULL GROUP BY prompt_id`), `@Upsert` per entity.
- `interface LocalStore` (rows are `Map<String, Any?>` keyed by column; booleans as `Boolean`, JSON columns as `String`):
  `suspend fun dirtyRows(table: String): List<Map<String, Any?>>`, `suspend fun get(table: String, id: String): Map<String, Any?>?`, `suspend fun applyIfNewer(table: String, row: Map<String, Any?>): Boolean` (the backend's `_apply` upsert with `WHERE excluded.updated_at > t.updated_at`, sets `dirty=0`), `suspend fun clearDirty(table: String, id: String, updatedAt: String)`, `suspend fun meta(key: String): String?`, `suspend fun setMeta(key: String, value: String)`, `suspend fun forgetSyncState()` (delete `cursor.%` keys, `dirty=1` on all five tables).
- `RoomLocalStore(db: JournalDatabase) : LocalStore` — raw SQL through `db.openHelper.writableDatabase`; columns from one `object Schema { val columns: Map<String, List<String>> }` defined next to it.
- `object WriteRules` (pure): `fun entry(existing: EntryEntity?, date: String, slot: Slot, mood: Int?, fields: Map<String, String>, suggested: Prompt?, now: String): EntryEntity` — if `existing` is non-null and not deleted, keep its `prompt_id`/`prompt_text` and `created_at`; otherwise take `suggested` (a null suggestion is allowed only when there are no candidates); `fields` JSON is `existing fields + new fields`. `fun checkin(habit: HabitEntity, date: String, value: Double, now: String): Pair<CheckinEntity, HabitEntity?>` — id `${habit.id}_$date`; second is the habit with `start_date = date` when `date < habit.start_date`. `fun thoughtRecord(existing: ThoughtRecordEntity?, input: ThoughtInput, now: String, newId: () -> String): ThoughtRecordEntity`. All stamp `updated_at = now`, `device = "android"`, `dirty = true`, `deleted = false`.
- `data class ThoughtInput(val date: String, val entryId: String?, val situation: String, val automaticThought: String, val emotions: List<Emotion>, val distortions: List<String>, val evidenceFor: String, val evidenceAgainst: String, val balancedThought: String)`; `@Serializable data class Emotion(val name: String, val before: Int, val after: Int? = null)`.
- `@Singleton class JournalRepository @Inject constructor(dao, content: ContentRepository, clock)`: `fun day(date: String, slot: Slot): Flow<DayState>`, `suspend fun saveEntry(date, slot, mood, fields)`, `suspend fun checkIn(habitId, date, value: Double)`, `suspend fun saveThought(id: String?, input: ThoughtInput): String`, `fun recentThoughts(today: String): Flow<List<ThoughtRecordEntity>>` (last 30 days), plus `val localEdits: SharedFlow<Unit>` emitted after every write (Task 6 schedules sync from it). `DayState(entry, suggestedPrompt, habits: List<HabitRow>)` — `suggestedPrompt` is null when the entry exists, else `Rotation.pick(builtins for the slot + activeCustomPrompts(slot), lastUsed(slot), date)`, `HabitRow(habit, value: Double?, streak: Int, week: Pair<Int,Int>)`. `ContentRepository` loads assets `prompts.json`/`distortions.json` once via `ContentParser`.

- [ ] **Step 1: Write the failing JVM tests.**
  - `SchemaTest`: parse `app/schemas/.../1.json`; for each table in `/mapping.json` `columns`, the Room table's column set == mapping columns + `dirty`; `sync_meta` exists.
  - `WriteRulesTest`: `entry keeps pinned prompt` (existing with prompt `p1`, suggested `p2` → `p1`); `entry pins suggestion on first save`; `entry revives deleted with new prompt`; `entry merges fields` (`{"intention":"a"}` + `{"answer":"b"}` → both); `checkin before start moves start_date` (habit start `2026-12-10`, checkin `2026-12-08` → habit `start_date == "2026-12-08"`, dirty, `updated_at == now`); `checkin on or after start leaves habit alone` (second is null); `every write stamps android dirty`.
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "com.ultimatejournal.app.data.*"` — Expected: FAIL.
- [ ] **Step 3: Implement entities, DAO, database (`version = 1, exportSchema = true`), `WriteRules`, `RoomLocalStore`, `JournalRepository`, `DatabaseModule`.** Build once so KSP writes `schemas/…/1.json`.
- [ ] **Step 4: Run** the JVM tests — Expected: PASS.
- [ ] **Step 5: Write the instrumented tests.** `LocalStoreContractTest` (in-memory Room): `applyIfNewer inserts missing`, `applyIfNewer skips equal and older`, `applyIfNewer replaces older and clears dirty`, `clearDirty only when updated_at matches`, `forgetSyncState drops cursors and marks all dirty`, `dirtyRows returns booleans and JSON strings`. `MigrationTest`: `MigrationTestHelper` creates v1 from the exported schema and opens it with `JournalDatabase` (the harness for future versions).
- [ ] **Step 6: Run on the emulator.** Start it: `"$LOCALAPPDATA/Android/Sdk/emulator/emulator" -avd Medium_Phone_API_36.1 -no-snapshot-save -no-audio &` (background), wait for `adb wait-for-device`, then `GW connectedDebugAndroidTest`. Expected: all instrumented tests PASS. Shut the emulator down after (`adb emu kill`) if memory is tight.
- [ ] **Step 7: Commit** `feat(android): Room store, write rules and LocalStore contract`

---

### Task 5: Sync engine (JVM-tested merge)

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/sync/{Mapping.kt,RemoteStore.kt,SyncEngine.kt}`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/sync/{MappingTest.kt,SyncEngineTest.kt,FakeRemoteStore.kt,FakeLocalStore.kt}`

**Interfaces:**
- `object Mapping`: `val order: List<String>` (`habits, prompts, entries, checkins, thought_records`), `fun collection(table): String`, `fun toDoc(table, row: Map<String, Any?>): Map<String, Any?>` (camelCase keys; `_BOOLS` → Boolean, `_FLOATS` → Double, `distortions` JSON string → `List<String>`; nulls kept as null like the backend), `fun fromDoc(table, fields: Map<String, Any?>): Map<String, Any?>` (defaults for missing optional fields; throws `IllegalArgumentException` on a missing required field; `Long`/`Double` → `Int` for int columns and `Double` for floats; `List` → JSON string; drops `syncedAt`). Column tables come from `data.Schema` (Task 4).
- `data class Cursor(val seconds: Long, val nanos: Int) : Comparable<Cursor>` with `encode(): String` = `"$seconds:$nanos"` and `Cursor.decode(s)`.
- `data class RemoteDoc(val id: String, val fields: Map<String, Any?>, val syncedAt: Cursor)`
- `interface RemoteStore { suspend fun pullSince(uid: String, collection: String, cursor: Cursor?): List<RemoteDoc>; suspend fun pushIfNewer(uid: String, collection: String, id: String, doc: Map<String, Any?>): PushOutcome }` — `pushIfNewer` runs one transaction: read the doc; if missing or its `updatedAt` < `doc["updatedAt"]` (string compare), write `doc + syncedAt=serverTimestamp()` and return `Written`; if its `updatedAt` > → `RemoteNewer(fields)`; equal → `Same`. Failures throw.
- `sealed interface PushOutcome { data object Written; data object Same; data class RemoteNewer(val fields: Map<String, Any?>) }`
- `data class SyncReport(val pushed: Map<String, Int>, val pulled: Map<String, Int>)`
- `class SyncEngine(local: LocalStore, remote: RemoteStore) { suspend fun syncOnce(uid: String): SyncReport; suspend fun onSignedIn(uid: String) }` — `onSignedIn`: compare with meta `account.uid`; different → `local.forgetSyncState()`; then set it. Push per table: for each dirty row, `pushIfNewer`; `Written`/`Same` → `clearDirty(id, row.updated_at)`; `RemoteNewer` → parse with `fromDoc` (malformed → log and leave dirty) and `applyIfNewer`; a thrown exception from one row propagates (the sync fails, remaining rows stay dirty) — same as the backend surfacing write failures. Pull per table: `pullSince(cursor.<collection>)`, `fromDoc` each (skip malformed), `applyIfNewer`, then set the cursor to the last doc's `syncedAt` (ordered ascending, `>=`).

- [ ] **Step 1: Write the failing tests.** Fakes: `FakeRemoteStore` holds `MutableMap<String, Pair<Map<String,Any?>, Cursor>>` per collection with a ticking server clock and a `phoneWrite`-style `webWrite(collection, doc)` helper, plus `failNextPush`; `FakeLocalStore` implements `LocalStore` over in-memory maps with the same semantics as the contract test.
  - `MappingTest`: round-trip every table using `/mapping.json` columns; `fromDoc coerces longs and doubles` (`mood: 7L` → `7`, `target: 8L` → `8.0`, `perWeek: 3.0` → `3`); `fromDoc missing required throws`; `toDoc distortions is a list`; `Mapping columns match fixture` (tables, collections, bools, floats, arrays equal `/mapping.json`).
  - `SyncEngineTest`: `push new row writes and clears dirty`; `push older remote overwrites`; `push newer remote applies locally`; `tie keeps local and clears dirty`; `edit during push stays dirty` (FakeLocalStore bumps `updated_at` between read and `clearDirty`); `failed push leaves row dirty and throws`; `pull applies newer, skips older`; `pull skips malformed doc and still advances cursor`; `pull with equal syncedAt is idempotent`; `habit edited on both sides` (web edit later than phone's start_date back-fill → web wins after sync; reverse → phone wins); `account switch clears cursors and marks dirty`; `same account keeps cursors`; `order is habits first`.
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "com.ultimatejournal.app.sync.*"` — Expected: FAIL.
- [ ] **Step 3: Implement `Mapping`, `Cursor`, `RemoteStore`, `PushOutcome`, `SyncEngine`.**
- [ ] **Step 4: Run** the same — Expected: PASS; then `GW testDebugUnitTest` — all JVM tests pass.
- [ ] **Step 5: Commit** `feat(android): sync engine mirroring the web merge`

---

### Task 6: Firebase wiring — sign-in, Firestore store, WorkManager

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/sync/{FirestoreRemoteStore.kt,SyncWorker.kt,SyncScheduler.kt,SyncStatus.kt}`, `.../auth/{AuthRepository.kt,GoogleSignIn.kt}`, `.../di/FirebaseModule.kt`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/sync/SyncStatusTest.kt`
- Modify: `JournalApplication.kt` (Hilt `Configuration.Provider` for WorkManager; enqueue sync on start), `AndroidManifest.xml` (INTERNET, ACCESS_NETWORK_STATE; remove default WorkManager initializer)

**Interfaces:**
- `FirestoreRemoteStore(db: FirebaseFirestore) : RemoteStore` — `users/{uid}/{collection}`; `pullSince` = `whereGreaterThanOrEqualTo("syncedAt", Timestamp)` (omitted when no cursor) `.orderBy("syncedAt").get(Source.SERVER)`; `pushIfNewer` = `db.runTransaction { tx -> … }.await()`. `FirebaseModule` sets `FirebaseFirestoreSettings` with `MemoryCacheSettings`.
- `AuthRepository`: `val user: StateFlow<SignedInUser?>` (`uid`, `email`), `suspend fun signIn(activity: Activity): Result<Unit>` (Credential Manager `GetGoogleIdOption(serverClientId = webClientId, filterByAuthorizedAccounts = false)`, where `webClientId` is read with `resources.getIdentifier("default_web_client_id", "string", packageName)` so the app still compiles and runs when `google-services.json` has no OAuth client (`val webClientId: String?`, null = sync not set up) → `GoogleAuthProvider.getCredential(idToken, null)` → `FirebaseAuth.signInWithCredential`; on success `SyncEngine.onSignedIn(uid)` then `SyncScheduler.now()`), `fun signOut()` (Firebase sign-out + `CredentialManager.clearCredentialState`; local data kept).
- `SyncScheduler`: `fun now()` (unique work `"sync"`, `ExistingWorkPolicy.REPLACE`, `NetworkType.CONNECTED`), `fun soon()` (same, `KEEP`, initial delay 10 s) — `soon()` is called on every `JournalRepository.localEdits` emission and on app start.
- `SyncWorker : CoroutineWorker` (`@HiltWorker`): no user → `success()`; runs `SyncEngine.syncOnce(uid)` under a `Mutex`; writes `SyncStatus`; network/transient error → `retry()`; other error → `failure()` with the message recorded.
- `SyncStatus` stored in `sync_meta` keys `status.lastSync`, `status.lastError`; `fun describe(lastSync: String?, now: Instant): String` → `"Never synced"`, `"Synced just now"` (< 1 min), `"Synced N min ago"`, `"Synced N h ago"`, else `"Synced on YYYY-MM-DD"`. `pending` = count of dirty rows across tables (DAO query).

- [ ] **Step 1: Write the failing test** `SyncStatusTest` for `describe` (null, 30 s, 5 min, 3 h, 2 days).
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "*SyncStatusTest"` — Expected: FAIL.
- [ ] **Step 3: Implement the files above.**
- [ ] **Step 4: Run** `GW testDebugUnitTest assembleDebug` — Expected: PASS, BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(android): Google sign-in, Firestore store and background sync`

---

### Task 7: Today screen with dictation

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/ui/theme/{Theme.kt,Color.kt}`, `.../ui/components/{DictationField.kt,SpeechInput.kt,MoodPicker.kt}`, `.../ui/today/{TodayScreen.kt,TodayViewModel.kt}`, `.../ui/navigation/JournalNavGraph.kt`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/ui/today/TodayLogicTest.kt`
- Modify: `MainActivity.kt` (set content to the nav graph; handle the reminder intent extra `slot`), `AndroidManifest.xml` (`RECORD_AUDIO`, `<queries>` for `RecognitionService`)

**Interfaces:**
- `object TodayLogic` (pure): `fun canGoForward(date: String, today: String): Boolean` (false when `date >= today`); `fun stepperNext(value: Double?, delta: Double): Double` (never below 0); `fun habitLabel(row: HabitRow): String` — daily `"streak N"`, weekly `"done/goal this week"`; numeric value shown as `"v/target unit"` with whole numbers printed without `.0`.
- `TodayViewModel(repo, clock)`: state `date`, `slot`, `DayState`; `fun setSlot(slot)`, `fun prevDay()`, `fun nextDay()`, `fun onMood(Int)`, `fun onField(key, text)` — local draft updates immediately, saves debounced 800 ms via `repo.saveEntry`; `fun toggle(habitId)` (boolean: 0 ↔ 1), `fun step(habitId, delta)`.
- `SpeechInput(context)`: `fun available(): Boolean` (`SpeechRecognizer.isRecognitionAvailable`), `fun listen(onText: (String) -> Unit, onEnd: () -> Unit)` with `RecognizerIntent.ACTION_RECOGNIZE_SPEECH`, `EXTRA_LANGUAGE_MODEL_FREE_FORM`, `EXTRA_PREFER_OFFLINE = true`; `stop()`.
- `DictationField(label, value, onValueChange, multiline)` — mic `IconButton` hidden when unavailable; asks `RECORD_AUDIO` on first tap; appends recognized text with a space separator.
- Theme: `JournalTheme(slot: Slot)` — dawn (morning) and dusk (evening) M3 color schemes derived from the `[data-light="dawn"]`/`[data-light="dusk"]` variables in `frontend/src/styles.css`.
- Screen per the spec sketch: date header with ‹ › (› disabled per `canGoForward`), Morning|Evening tabs (initial `Dates.defaultSlot(LocalTime.now())`, or the intent's `slot`), mood 1–10, Intention (morning) / What went well (evening), the prompt text and Your answer, habits (read-only list in morning; toggles/steppers with labels in evening), and in the evening an "Open a thought record" button that navigates to Task 8's editor with `entryId = "${date}_evening"`. Top-bar actions: Thought records, Settings.

- [ ] **Step 1: Write the failing test** `TodayLogicTest`: `canGoForward("2026-12-11","2026-12-12") == true`, `canGoForward("2026-12-12","2026-12-12") == false`; `stepperNext(0.0,-1.0) == 0.0`, `stepperNext(null,1.0) == 1.0`; `habitLabel` daily streak 4 → `"streak 4"`, weekly 3/5 → `"3/5 this week"`, numeric `5.0/8.0 glasses` → `"5/8 glasses"`.
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "*TodayLogicTest"` — Expected: FAIL.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `GW testDebugUnitTest assembleDebug` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): Today screen with dictation`

---

### Task 8: Thought records

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/ui/thought/{ThoughtListScreen.kt,ThoughtEditorScreen.kt,ThoughtViewModel.kt,ThoughtLogic.kt}`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/ui/thought/ThoughtLogicTest.kt`
- Modify: `JournalNavGraph.kt` (routes `thoughts`, `thought?id={id}&entryId={entryId}`)

**Interfaces:**
- `object ThoughtLogic`: `fun canSave(input: ThoughtInput): Boolean` (automatic thought non-blank; every emotion has a non-blank name and `before` in 0..100, `after` null or 0..100); `fun clampRating(text: String): Int?` (digits only, 0..100, blank → null); `fun knownDistortions(selected: List<String>, known: Set<String>): List<String>` (drops unknown ids, keeps order).
- `ThoughtViewModel(repo, content)`: loads an existing record or starts a new one (`date = Dates.today()`, `entryId` from the route); edits held in state; `save()` calls `repo.saveThought` only when `canSave` (explicit Save button, not autosave — matches the web's form); back navigation after save.
- List screen: last 30 days, newest first, each row date + automatic thought (one line) + traps count; FAB "New thought record".
- Editor: What happened, Automatic thought, Emotions (rows: name, before 0–100, after 0–100, add/remove), Thinking traps as `FilterChip`s from `distortions.json` (name; description in a supporting line), Evidence for, Evidence against, Balanced thought — every text field a `DictationField`.

- [ ] **Step 1: Write the failing test** `ThoughtLogicTest`: blank automatic thought → `canSave` false; emotion `before = 101` → false; valid → true; `clampRating("150") == null`, `clampRating("") == null`, `clampRating("40") == 40`; `knownDistortions(listOf("labeling","bogus","mind_reading"), setOf("labeling","mind_reading")) == listOf("labeling","mind_reading")`.
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "*ThoughtLogicTest"` — Expected: FAIL.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `GW testDebugUnitTest assembleDebug` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): thought records`

---

### Task 9: Settings and reminders

**Files:**
- Create: `android/app/src/main/kotlin/com/ultimatejournal/app/ui/settings/{SettingsScreen.kt,SettingsViewModel.kt}`, `.../notify/{ReminderScheduler.kt,ReminderReceiver.kt,BootReceiver.kt,ReminderLogic.kt,ReminderPrefs.kt}`
- Test: `android/app/src/test/kotlin/com/ultimatejournal/app/notify/ReminderLogicTest.kt`
- Modify: `AndroidManifest.xml` (`POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, receivers), `JournalApplication.kt` (notification channel `reminders`; schedule on start), `JournalNavGraph.kt`

**Interfaces:**
- `object ReminderLogic`: `fun nextTrigger(now: ZonedDateTime, time: LocalTime): ZonedDateTime` (today at `time` if still ahead, else tomorrow); `fun shouldNotify(entryExists: Boolean): Boolean`.
- `ReminderPrefs` (SharedPreferences `reminders`): `morning` default `07:30`, `evening` default `21:00`, `enabled` default true.
- `ReminderScheduler`: `fun scheduleAll()` — one `AlarmManager.setAndAllowWhileIdle(RTC_WAKEUP, …)` per slot with a slot-specific `PendingIntent` (request codes 1 morning, 2 evening); `ReminderReceiver` checks `shouldNotify` against `entries` for today's `{date}_{slot}` (non-deleted), posts "Morning check-in" / "Evening check-in" with a content intent opening `MainActivity` with extra `slot`, then reschedules that slot. `BootReceiver` calls `scheduleAll()`.
- Settings screen: account (Sign in with Google / signed-in email + Sign out), sync (`SyncStatus.describe`, last error if any, pending count, Sync now → `SyncScheduler.now()`; the sign-in button is disabled with "Sync isn't set up" when `AuthRepository.webClientId` is null), reminders (enable switch, two time pickers; changing reschedules; asks `POST_NOTIFICATIONS` on 33+ when enabled).

- [ ] **Step 1: Write the failing test** `ReminderLogicTest`: now 06:00, time 07:30 → same day 07:30; now 08:00 → next day 07:30; across a DST change (`America/New_York`, 2026-03-08 01:00, time 07:30) → 2026-03-08T07:30-04:00; `shouldNotify(true) == false`.
- [ ] **Step 2: Run** `GW testDebugUnitTest --tests "*ReminderLogicTest"` — Expected: FAIL.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `GW testDebugUnitTest assembleDebug` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(android): settings and morning/evening reminders`

---

### Task 10: Register the signing key, live checks, docs

This task changes Firebase (outside the repo): **stop and ask the user before Step 2's apply**, showing the plan.

**Files:**
- Modify: `infra/terraform.tfvars` (gitignored; add `android_sha1_hashes`), `README.md` (Android section), `CLAUDE.md` (android layout, Gradle command, rules), `docs/sync.md` ("Android implementation:" line → the real files and tests), `android/README.md` (create: build, run, tests, emulator)

- [ ] **Step 1: Read the debug SHA-1:** `"/c/Program Files/Android/Android Studio/jbr/bin/keytool" -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android | grep SHA1`. Add it to `infra/terraform.tfvars` as `android_sha1_hashes = ["…"]`.
- [ ] **Step 2: Plan, then ask.** `cd infra && terraform plan -out=tfplan`. Expected: `0 to add, 1 to change, 0 to destroy` (the Android app's `sha1_hashes`; data sources re-read). Show the user; apply only on approval: `terraform apply tfplan`, then `rm tfplan`.
- [ ] **Step 3: Refresh the config:** `cd backend && uv run python ../scripts/render_env.py`; confirm `google-services.json` now has an `oauth_client` with `client_type: 3` (print only the count of clients, not ids). `GW assembleDebug`.
- [ ] **Step 4: Run on the emulator:** start the AVD, `GW installDebug`, launch `adb shell am start -n com.ultimatejournal.app/.MainActivity`. With the user: sign in with Google; write a morning entry; airplane mode (`adb shell cmd connectivity airplane-mode enable`), dictate or type an evening entry and tick a habit; disable airplane mode; confirm Settings shows synced and 0 pending; start the web app (`cd backend && uv run journal`), Sync now there, and confirm the entries and check-in appear. Then edit the same entry on both, the web one later → after syncing both, both show the web edit. Run `uv run python ../scripts/check_rules.py` from `backend/` (3 PASS).
- [ ] **Step 5: Docs.** Update the files listed above; then `cd backend && uv run pytest -q`, `cd frontend && npm test`, `GW testDebugUnitTest` all pass.
- [ ] **Step 6: Commit** `docs: Android setup, layout and sync implementation pointers` (verify no `google-services.json`, `tfvars` or `tfplan` staged).
