# Cloud sync contract (web ↔ Android)

The local web app and the Phase 3 Android app share one Firestore database, provisioned by `infra/`. They never talk to each other directly. Each one signs in with Google through Firebase Auth, so both see the same `uid`, and each reads and writes only `users/{uid}/...`. Any client that follows this document can take part.

- **Web implementation:** `backend/app/cloud/sync.py` (the merge) and `backend/app/cloud/mapping.py` (the fields). Tested in `backend/tests/test_sync.py` and `test_mapping.py`.
- **Android implementation:** `android/app/src/main/kotlin/com/ultimatejournal/app/sync/` (`SyncEngine.kt` the merge, `Mapping.kt` the fields, `FirestoreRemoteStore.kt` the conditional writes, `SyncWorker.kt`/`SyncScheduler.kt` the background runs) and `data/LocalStore.kt` + `RoomLocalStore.kt` (`applyIfNewer`). Unit tests in `android/app/src/test/.../sync/` (`SyncEngineTest`, `MappingTest`, `SyncUntilCleanTest`, `SyncStatusTest`) against the shared `fixtures/`; `LocalStoreContractTest` and `MigrationTest` run on a device (`androidTest/.../data/`).

## Conventions
- **One doc per local row.** The doc id is the row id:
  - entries are `{date}_{slot}`, so the same day's morning entry written on two devices is one doc;
  - check-ins are `{habitId}_{date}`;
  - everything else is a UUID v4.
- **Field names are camelCase.** Local columns are snake_case: `prompt_text` ↔ `promptText`.
- **`createdAt` and `updatedAt` are ISO strings written by the client**, in UTC with milliseconds: `2026-12-09T07:15:02.123Z`. Always use exactly this format, because the merge compares them as strings.
- **`syncedAt` is set by the server on every write.** Use `FieldValue.serverTimestamp()`, or the REST `REQUEST_TIME` transform. Clients never set it themselves, and never store it locally.
- **`device` is `"web"` or `"android"`.** It is for information only.
- **`deleted` is a boolean.** Deleted records stay as markers for good. Firestore rules deny delete, so a client can't remove a doc.
- **`fields`, `emotions` and `answers` are JSON strings.** `distortions` is a real array of strings.
- **`target` and `value` are always doubles,** even when whole, so Kotlin reads a `Double`.

## Collections
Every collection also has these fields:

| field | type | notes |
|---|---|---|
| id | string | same as the doc id |
| createdAt | string | ISO, client time |
| updatedAt | string | ISO, client time; the merge key |
| deleted | bool | marker; hidden everywhere when true |
| device | string | `web` or `android` |
| syncedAt | timestamp | server time; pull cursor |

### `entries/{date}_{slot}`
| field | type | notes |
|---|---|---|
| date | string | local `YYYY-MM-DD` |
| slot | string | `morning` or `evening` |
| mood | int? | 1–10 |
| promptId | string? | built-in or custom prompt id; pinned on first save |
| promptText | string? | the prompt as shown, pinned on first save |
| fields | string (JSON) | object of answers: `intention`, `answer`, `went_well`, … |

### `habits/{uuid}`
| field | type | notes |
|---|---|---|
| name | string | |
| kind | string | `boolean` or `numeric` |
| unit | string? | numeric only |
| target | double? | numeric only; a limit for bad habits; missing = tracking only (no goal) |
| frequency | string | `daily` or `weekly` |
| perWeek | int? | weekly only; good: days to meet (1–7), bad: most slip days allowed (0–6) |
| startDate | string | local `YYYY-MM-DD` the habit counts from |
| archived | bool | archived habits keep their history |
| sort | int | display order |
| polarity | string | `good` or `bad` (a tick is a slip); missing = `good` |
| color | string? | swatch name (`green`, `red`, `amber`, `blue`, `teal`, `purple`, `pink`, `slate`); missing = polarity default |

### `checkins/{habitId}_{date}`
| field | type | notes |
|---|---|---|
| habitId | string | may arrive before its habit; there's no foreign key |
| date | string | local `YYYY-MM-DD` |
| value | double | 1.0 = done for boolean habits |

### `thoughtRecords/{uuid}`
| field | type | notes |
|---|---|---|
| entryId | string? | the entry it was opened from |
| date | string | local `YYYY-MM-DD` |
| situation, automaticThought, evidenceFor, evidenceAgainst, balancedThought | string | |
| emotions | string (JSON) | `[{"name", "before", "after"}]`, ratings 0–100, `after` may be null |
| distortions | array<string> | thinking-trap ids from `content/distortions.json` |

### `prompts/{uuid}`: custom prompts only
| field | type | notes |
|---|---|---|
| text | string | |
| slot | string | `morning` or `evening` |
| technique | string | |
| active | bool | |

The built-in prompts ship with each app and are never synced.

### `worksheets/{uuid}`: filled-in CBT worksheets
| field | type | notes |
|---|---|---|
| entryId | string? | the entry it was opened from |
| date | string | local `YYYY-MM-DD` |
| templateId | string | worksheet id from `content/worksheets.json`; may be one this client doesn't know |
| answers | string (JSON) | object keyed by the template's field ids; keep keys you don't know |

### `quotes/{uuid}`: the user's own quotes only
| field | type | notes |
|---|---|---|
| text | string | |
| author | string | may be empty |
| slot | string | `morning`, `evening` or `both` |
| active | bool | |
| startDate | string | local `YYYY-MM-DD` it was added; it isn't shown on earlier days |

The built-in quotes ship with each app and are never synced.

## Merge rule
The copy with the later `updatedAt` wins. **On a tie, the local copy stays.** This applies to deletes as well: a delete is just a newer version with `deleted: true`.

## Local state each client keeps
- A `dirty` flag per row. Set it on every local write, together with a fresh `updatedAt`.
- One cursor per collection: the largest `syncedAt` received so far.
- The uid of the account it last synced with. Keep it when the user signs out (see Account switch).

## Push
For each collection, push in the order habits, prompts, entries, checkins, thoughtRecords, worksheets, quotes:
1. Read the dirty rows, and fetch their docs with one batch get.
2. For each row:
   - **No doc:** write it with the precondition `exists = false`.
   - **Doc's `updatedAt` is later:** apply the doc locally (see Apply) and clear dirty.
   - **Same `updatedAt`:** just clear dirty.
   - **Doc's `updatedAt` is earlier:** write it with the precondition `updateTime =` the doc's `updateTime`.
3. Every write sets `syncedAt` to the server time.
4. Each write succeeds or fails on its own. A failed precondition means another device wrote in between. Leave that row dirty; the next sync settles it by `updatedAt`. Any other failure, such as permission denied, quota or the service being unavailable, fails the whole sync and is shown to the user.
5. Clear dirty only where the row's `updatedAt` still equals the value that was pushed (`UPDATE … SET dirty = 0 WHERE id = ? AND updated_at = ?`). An edit made while the sync was running then stays dirty and goes up next time.

## Pull
After pushing, for each collection in the same order:
1. Query `where syncedAt >= cursor orderBy syncedAt`. With no cursor yet, get the whole collection.
   Use `>=`, not `>`: another device's commit can land later in the same millisecond as the cursor.
   The boundary docs come back again, and the merge rule makes them no-ops.
2. Apply each doc (see Apply).
3. Set the cursor to the last doc's `syncedAt`.

You will also get back your own writes. The merge rule makes them no-ops.

## Apply
- Write the doc into the local row only if there is no local row, or if the doc's `updatedAt` is later than the local one.
- Do the comparison and the write in one statement or transaction, so a local edit can't slip in between.
- Write every field as-is, including `updatedAt` and `device`, and set `dirty = 0`. Never go through the normal save path, which would stamp a new `updatedAt`.
- Skip and log a doc that lacks a required field. Don't fail the whole sync.

## Account switch
On sign-in, compare the new `uid` with the uid **last synced**, which you keep even after a sign-out. If they differ, drop every cursor and mark every row dirty. Everything is then pushed to the new account and its docs are pulled. Signing in again with the same account keeps the cursors, even after a sign-out.

Signing out keeps all local data.

## What the Android app must do
- Write `device: "android"` and a fresh `updatedAt` on every local edit, and set `dirty`.
- Never write blindly; check before every write. The Android SDK has no `exists`/`updateTime`
  preconditions and no batch get, so do the Push steps in `runTransaction { … }`: read each dirty
  row's doc with `transaction.get`, compare `updatedAt`, then `transaction.set` the row or apply the doc.
  Run one transaction per doc or per small chunk. A transaction that fails, offline or because of
  contention, leaves those rows dirty for the next sync.
- Write `updatedAt` with a fixed `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` UTC formatter. Never use
  `Instant.toString()`, which drops a zero fraction or adds microseconds and breaks the string comparison.
- Set `syncedAt` with the server timestamp, never a client time.
- Never delete a doc. Write `deleted: true` instead.
- Treat a check-in whose habit isn't there yet as normal.

## Rules (`infra/firestore.rules`)
- Each user may read, create and update only `users/{uid}/{collection}/{id}` in the six collections above.
- Delete is denied.
- Check the live project with `uv run python scripts/check_rules.py` (run it from `backend/`).
