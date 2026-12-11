# Phase 2: Cloud + Sync Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Use Terraform to set up a dedicated Firebase project on GCP, then sync the local journal both ways with Firestore under the user's own Google sign-in. The app also gets a Dockerfile.

**Architecture:**
- **Infrastructure:** flat Terraform in `infra/`, adapted from mequizme without Sentry.
- **Backend:** `app/cloud/` holds four modules, each adapted from mequizme's `app/cloud/` and made generic over the 5 synced tables:
  - a Firestore REST client (`firestore.py`);
  - token handling (`auth.py`);
  - a pure row↔doc mapping (`mapping.py`);
  - the sync engine (`sync.py`), with the later `updatedAt` winning.
- **Service:** `CloudService` owns the sign-in state and runs a background loop. `/api/cloud/*` exposes it.
- **Frontend:** the browser only signs in with Google and hands the tokens to the backend. A `CloudSync` control in the nav shows status and has a "Sync now" button.

**Tech Stack:** Terraform ≥1.5 (google and google-beta ~> 6), FastAPI, httpx (now a runtime dependency), sqlite3, React 18, firebase JS SDK ^13 (lazy-loaded), Vitest, pytest.

**Spec:** `docs/superpowers/specs/2026-12-09-ultimate-journal-design.md`. Read the "Phase 2" and "Phase 2 decisions" sections and the "Sync contract".

## Global Constraints
- **Firestore paths:** everything lives under `users/{uid}/`.
- **Collections:** `entries`, `habits`, `checkins`, `thoughtRecords`, `prompts`. Doc id = local row id.
- **Field names** are camelCase.
  - `fields` and `emotions` are JSON **strings**; `distortions` is `array<string>`.
  - `deleted`, `archived` and `active` are booleans.
  - `createdAt`/`updatedAt` are client ISO strings (`YYYY-MM-DDTHH:MM:SS.mmmZ`).
  - `syncedAt` is a server timestamp (`REQUEST_TIME`).
  - `device` is `"web"` or `"android"`.
- **Merge:** remote replaces local only if `remote.updatedAt > local.updated_at`. A tie keeps the local copy.
  - Pushes are conditional: `exists=false` when there's no cloud doc, otherwise `updateTime` of the doc we compared against.
  - Clear `dirty` only where `updated_at` still equals the value that was pushed.
- **Never hard-delete.** This applies to local rows and cloud docs alike; the rules deny delete.
- **Env vars:**
  - `JOURNAL_FIREBASE_API_KEY`, `JOURNAL_FIREBASE_PROJECT`, `JOURNAL_FIREBASE_AUTH_DOMAIN`, `JOURNAL_FIREBASE_APP_ID`
  - `JOURNAL_SYNC_INTERVAL` (seconds, default 300; 0 disables the loop)
  - `JOURNAL_HOST` (default 127.0.0.1), `JOURNAL_PORT` (default 8000)
- **Env file:** `backend/.env` is loaded by `app.server:main` only. Variables already set in the environment win.
- **No secrets in git:** `infra/terraform.tfvars`, `infra/*.tfstate*`, `infra/.terraform/`, `backend/.env` and `android/app/google-services.json` are gitignored.
- **Network calls happen outside DB transactions.** This is the same rule as mequizme's sync.
- **Existing Phase 1 rules still hold:** see CLAUDE.md. Dates come from the client; write through `store.py`; Markdown export quotes user text.

## Review Focus
1. **Tombstones:** a habit archived or deleted on one device must stay deleted after sync on the other. A sync must never bring back a deleted row.
2. **Editing while a sync runs:** an autosave that lands between the push read and the dirty-clear must stay dirty and go up next time.
3. **A concurrent phone write between `batchGet` and `commit`:** the precondition fails, the local row stays dirty, and the next sync settles it by `updatedAt`.
4. **Account switch:** signing in as a different Google account must not keep the old cursors. Everything gets pushed to the new account.
5. **Expired or revoked refresh token:** the user sees "sign in again" (401). The background loop must not crash or spin.

---

### Task 1: Terraform for a dedicated Firebase project

**Files:**
- Create: `infra/versions.tf`, `infra/variables.tf`, `infra/main.tf`, `infra/outputs.tf`, `infra/firestore.rules`, `infra/README.md`, `infra/terraform.tfvars.example`
- Modify: `.gitignore`

**Interfaces:**
- Produces:
  - Terraform outputs `firebase_web_config` (sensitive map `apiKey`, `authDomain`, `projectId`, `appId`), `android_app_id` and `google_services_json` (sensitive).
  - Variables `project_id` (required), `region` = `us-east4`, `firestore_location` = `us-east4`, `android_package_name` = `com.ultimatejournal.app`, `android_sha1_hashes` = `[]`.

- [ ] **Step 1:** Copy mequizme's `versions.tf`, `variables.tf`, `main.tf` and `outputs.tf` (in `C:\Users\gccar\Documents\databricks\mequizme\infra`), with these changes:
  - drop the sentry provider, variables, outputs and the `sentry.tf` file;
  - rename the resources to `journal` and the display names to "Ultimate Journal";
  - keep the commented `backend "gcs"` note with prefix `ultimate-journal`.
- [ ] **Step 2:** Write `firestore.rules`:
  ```
  rules_version = '2';
  service cloud.firestore {
    match /databases/{database}/documents {
      function isOwner(uid) { return request.auth != null && request.auth.uid == uid; }
      // Deleted records stay as markers (deleted: true); no client may remove a doc.
      match /users/{uid}/{collection}/{id} {
        allow read, create, update: if isOwner(uid)
          && collection in ['entries', 'habits', 'checkins', 'thoughtRecords', 'prompts'];
      }
    }
  }
  ```
- [ ] **Step 3:** Write `infra/README.md`. It covers first-time setup:
  1. `gcloud projects create ultimate-journal-<suffix>`;
  2. `gcloud auth application-default login`;
  3. `terraform init && terraform apply -var project_id=...`;
  4. enable Google sign-in in the Firebase console;
  5. `uv run python ../scripts/render_env.py`;
  6. open http://localhost:8000.

  Also write `terraform.tfvars.example`. Add `infra/.terraform/`, `infra/*.tfstate*`, `infra/terraform.tfvars` and `android/app/google-services.json` to `.gitignore`.
- [ ] **Step 4:** Validate.
  - Run: `cd infra; terraform fmt -check; terraform init -backend=false; terraform validate`
  - Expected: `Success! The configuration is valid.` and fmt prints nothing.
- [ ] **Step 5:** Commit `feat(infra): terraform for a dedicated Firebase project`. The `.terraform.lock.hcl` is committed; `.terraform/` is not.

### Task 2: Firestore REST client and auth (adapted from mequizme)

**Files:**
- Create: `backend/app/cloud/__init__.py`, `backend/app/cloud/firestore.py`, `backend/app/cloud/auth.py`, `backend/tests/fake_firestore.py`, `backend/tests/test_firestore_client.py`
- Modify: `backend/pyproject.toml` (move `httpx>=0.27` to the runtime dependencies)

**Interfaces:**
- Produces, in `firestore.py`:
  - `encode(v)`, `decode(v)`, `encode_fields`, `decode_fields`;
  - `class Firestore(http, project, token)` with `name(path)`, static `set(name, fields, *, server_time=None, exists=None, update_time=None)`, `batch_write(writes) -> list[int]`, `query_since(parent, collection, field, after) -> list[dict]` and `batch_get(names) -> dict[str, dict|None]`;
  - constants `OK`, `FAILED_PRECONDITION`, `ALREADY_EXISTS` and `FirestoreError`.
- Produces, in `auth.py`:
  - `AuthError`;
  - `verify(http, api_key, id_token) -> {"uid", "email"}`;
  - `TokenSource(http, api_key, refresh_token)`, which is callable and returns an ID token.
  - Account storage lives in Task 5, not here.
- `fake_firestore.FakeFirestore` follows mequizme's design:
  - uses `MockTransport`;
  - tokens `good-<uid>` / `rt-<uid>` / `id-<uid>`;
  - drop the `APPEND_ONLY` rule and return code 7 for any `delete` write (rules deny delete);
  - add `phone_write(path, fields)` and a `before_commit: Callable | None` hook that is called inside `:commit` before the writes apply (Task 4 uses it).

- [ ] **Step 1:** Write the failing test in `test_firestore_client.py`. The cases:
  - encode/decode round-trips each of None, bool, int, float, str, list, dict and datetime;
  - `batch_write` with one stale `update_time` among 3 writes returns `[OK, FAILED_PRECONDITION, OK]`, and the other two landed;
  - a delete write returns 7 (PERMISSION_DENIED);
  - `query_since` with `after=None` returns all docs ordered by `syncedAt`, and with the last `syncedAt` returns `[]`;
  - writing under another uid returns 7;
  - `verify` with `"bad"` raises `AuthError`;
  - `TokenSource` refreshes once and reuses the token within its lifetime (count the fake's securetoken calls).
- [ ] **Step 2:** `cd backend; uv run pytest tests/test_firestore_client.py -q`. Expected: it fails with `ModuleNotFoundError: app.cloud`.
- [ ] **Step 3:** Port `firestore.py` and the `verify`/`TokenSource` parts of `auth.py` from mequizme. Leave out the mequizme-specific imports (`app.core.schema`).
- [ ] **Step 4:** Run the same command. Expected: pass. Then run `uv run pytest -q`; expected: all pass.
- [ ] **Step 5:** Commit `feat(cloud): Firestore REST client and Firebase token handling`.

### Task 3: Row ↔ Firestore doc mapping

**Files:**
- Create: `backend/app/cloud/mapping.py`, `backend/tests/test_mapping.py`

**Interfaces:**
- Produces:
  - `COLLECTIONS: dict[str, str]`, mapping table to collection: `{"entries": "entries", "habits": "habits", "checkins": "checkins", "thought_records": "thoughtRecords", "prompts": "prompts"}`.
  - `to_doc(table: str, row: dict) -> dict`. It takes a raw sqlite row as a dict, with JSON columns still as strings. It returns camelCase fields, with no `dirty` and no `syncedAt`.
  - `from_doc(table: str, fields: dict) -> dict`. It returns a dict of sqlite column values (JSON columns as strings, booleans as 0/1, no `dirty`). It ignores unknown fields such as `syncedAt`, and fills a missing optional field with the column default.
- Conversion rules:
  - snake_case ↔ camelCase by rule (`prompt_text` ↔ `promptText`, `per_week` ↔ `perWeek`, `entry_id` ↔ `entryId`);
  - `deleted`/`archived`/`active` are int ↔ bool;
  - `distortions` is a JSON string locally and an array in the cloud;
  - `fields` and `emotions` stay strings;
  - `target`/`value` are always floats in the doc, even when whole (so Kotlin reads a Double).

- [ ] **Step 1:** Write the failing test. The cases:
  - for each table, take a fixture row and check `from_doc(t, to_doc(t, row)) == row` minus `dirty`;
  - `to_doc("thought_records", ...)["distortions"] == ["catastrophizing"]`;
  - `to_doc("habits", ...)["archived"] is False`;
  - `to_doc("checkins", {"value": 1, ...})["value"] == 1.0` and is a float;
  - `from_doc` of an entry doc with an extra `syncedAt` field ignores it;
  - an unknown table raises `ValueError`.
- [ ] **Step 2:** Run `uv run pytest tests/test_mapping.py -q`. Expected: it fails on the import.
- [ ] **Step 3:** Implement it, deriving the columns from `PRAGMA`-free static lists. Mapping is pure, so define per-table column lists in `mapping.py`, checked against `db.SCHEMA` by a test: `set(columns) == set(PRAGMA table_info) - {"dirty"}` on a fresh DB.
- [ ] **Step 4:** Run the test. Expected: pass. Then run the full suite; expected: all pass.
- [ ] **Step 5:** Commit `feat(cloud): row/doc mapping for the five synced collections`.

### Task 4: Sync engine

**Files:**
- Create: `backend/app/cloud/sync.py`, `backend/tests/test_sync.py`
- Modify: `backend/app/core/db.py`
  - `SCHEMA_VERSION = 2`;
  - add `CREATE TABLE IF NOT EXISTS sync_meta (key TEXT PRIMARY KEY, value TEXT)`;
  - add `CREATE TABLE IF NOT EXISTS cloud_account (id INTEGER PRIMARY KEY CHECK (id = 1), uid TEXT NOT NULL, email TEXT, refresh_token TEXT NOT NULL, connected_at TEXT NOT NULL)`.

**Interfaces:**
- Consumes: `Firestore`, `mapping.COLLECTIONS`, `to_doc`, `from_doc`, `Database`.
- Produces:
  - `sync_once(db: Database, fs: Firestore, uid: str) -> SyncReport`, a dataclass with `pushed: dict[str,int]`, `pulled: dict[str,int]` and `as_dict()`;
  - `get_meta(db, key)` and `set_meta(db, key, value)`;
  - `forget_sync_state(conn)`, which deletes all `sync_meta` keys starting with `cursor.` and sets `dirty = 1` on every row of the 5 tables.
- Order: push all tables (habits, prompts, entries, checkins, thought_records), then pull in the same order. Cursor keys are `cursor.<collection>`.
- Push for one table:
  1. Read the dirty rows.
  2. `batch_get` their docs.
  3. For each row:
     - no doc: write with `exists=False`;
     - `remote.updatedAt > local.updated_at`: apply the remote row and clear dirty;
     - `remote.updatedAt == local.updated_at`: just clear dirty;
     - otherwise: write with `update_time=doc.updateTime`.
  4. Writes carry `server_time="syncedAt"`.
  5. After `batch_write`, clear dirty with `UPDATE ... SET dirty=0 WHERE id=? AND updated_at=?`, only for `OK` codes.
- Apply remote (shared by push and pull):
  - `INSERT ... ON CONFLICT(id) DO UPDATE` with every column from `from_doc`, `dirty=0`;
  - only when there's no local row, or `remote.updatedAt > local.updated_at`;
  - never through `store.upsert`, which would restamp `updated_at`.

- [ ] **Step 1:** Write the failing tests in `test_sync.py`. Fixtures:
  - `fake = FakeFirestore()`;
  - `fs = Firestore(httpx.Client(transport=fake.transport()), PROJECT, TokenSource(... "rt-alice"))`;
  - a `Database` in tmp, with rows created through `store.upsert` (monkeypatch `clock.now_iso` for exact times).

  The tests:
  - `test_push_new_rows_creates_docs`: a habit and an entry become docs with camelCase fields and a `syncedAt`, and the rows are no longer dirty.
  - `test_pull_phone_doc_creates_local_row`: `fake.phone_write("users/alice/entries/2026-12-09_morning", {...,"device":"android"})` → a local row with `dirty == 0` and `device == "android"`.
  - `test_remote_newer_wins_over_dirty_local`, `test_local_newer_overwrites_remote` and `test_tie_keeps_local_and_clears_dirty`.
  - `test_tombstone_round_trip`:
    - a local `soft_delete` pushes `deleted: True`;
    - a phone doc with `deleted: True` hides the row from `store.list_rows`;
    - a later sync with no changes doesn't revive it.
  - `test_edit_during_sync_stays_dirty`: `fake.before_commit` calls `store.upsert` on the same row with a later time. After the sync the row is dirty and `updated_at` is the later time. The next `sync_once` pushes it.
  - `test_precondition_failure_leaves_dirty`: `fake.before_commit` calls `phone_write` on the same doc with a newer `updatedAt`. After the sync the row is still dirty; the second sync applies the phone version and clears dirty.
  - `test_cursor_incremental`: a second `sync_once` with no changes reports all zeros and doesn't re-apply.
  - `test_forget_sync_state_marks_all_dirty_and_clears_cursors`.
  - `test_checkin_before_habit_pulled`: a phone check-in for an unknown habit id still lands (no foreign key).
- [ ] **Step 2:** Run `uv run pytest tests/test_sync.py -q`. Expected: it fails on the import.
- [ ] **Step 3:** Implement `sync.py` and the schema change. `Database.init` is idempotent, so a v1 DB gains the new tables on startup; add a `test_db` case asserting that `user_version == 2` and the tables exist after init on a v1 file.
- [ ] **Step 4:** Run the tests. Expected: pass. Then run `uv run pytest -q`; expected: all pass.
- [ ] **Step 5:** Commit `feat(cloud): two-way sync, later updatedAt wins, tombstones kept`.

### Task 5: Cloud service, API and background loop

**Files:**
- Create: `backend/app/cloud/service.py`, `backend/app/api/cloud.py`, `backend/tests/test_cloud_api.py`
- Modify:
  - `backend/app/cloud/auth.py`: add `save_account(conn, uid, email, refresh_token)`, which calls `forget_sync_state` when the uid changes, plus `load_account(conn)`.
  - `backend/app/main.py`: `create_app(..., cloud_http: httpx.Client | None = None)`; `app.state.cloud = CloudService.from_env(db, cloud_http)`; a lifespan that starts and stops the loop; register `cloud.router`.

**Interfaces:**
- Consumes: `sync_once`, `TokenSource`, `verify`, `get_meta`/`set_meta`.
- Produces:
  - `CloudService` with `configured`, `connect(id_token, refresh_token) -> status`, `disconnect()`, `status() -> dict`, `sync_now() -> SyncReport`, `start()` and `stop()`, modeled on mequizme's `service.py`.
    - `status()` returns `configured`, `connected`, `email`, `lastSync`, `lastError`, `pending` (the sum of dirty rows across the 5 tables) and `syncing`.
    - It also returns `firebase`: `{apiKey, authDomain, projectId, appId}` when configured, else `null`.
  - The routes, all under `/api/cloud`:
    - `GET /status`;
    - `POST /session {idToken, refreshToken}`: 409 if not configured, 401 on a bad token;
    - `DELETE /session` → 204;
    - `POST /sync` → `{pushed, pulled, status}`: 409 if not connected, 401 on `AuthError`, 502 on `FirestoreError`.
- The loop runs every `JOURNAL_SYNC_INTERVAL` seconds while connected, and logs and continues on errors. On `AuthError` it records `lastError` = "Cloud session expired; sign in again" and keeps waiting; it doesn't retry in a tight loop.

- [ ] **Step 1:** Write the failing tests in `test_cloud_api.py`. The client fixture sets the env vars `JOURNAL_FIREBASE_API_KEY=test-key`, `JOURNAL_FIREBASE_PROJECT=test-project` and `JOURNAL_SYNC_INTERVAL=0`, and passes `cloud_http=httpx.Client(transport=fake.transport())`. The tests:
  - `test_status_unconfigured`: no env → `configured False`, `firebase None`.
  - `test_status_configured_exposes_web_config`.
  - `test_connect_bad_token_401`.
  - `test_connect_then_sync_pushes_entry`: PUT an entry via the API, then POST `/session` with `good-alice`/`rt-alice`, then POST `/sync` → `pushed.entries == 1`, and `fake.get("users/alice/entries/<id>")` holds `promptText`.
  - `test_sync_not_connected_409`.
  - `test_switch_account_repushes_everything`: connect as alice and sync, then connect as bob and sync → bob has every row.
  - `test_revoked_refresh_token_401_and_last_error`: save the account with `rt-` replaced by `bad` → 401, and the status shows `lastError`.
  - `test_disconnect_keeps_local_data`.
- [ ] **Step 2:** Run `uv run pytest tests/test_cloud_api.py -q`. Expected: it fails.
- [ ] **Step 3:** Implement it. Keep the refresh token out of every response and log line.
- [ ] **Step 4:** Run the tests. Expected: pass. Then run `uv run pytest -q`; expected: all pass.
- [ ] **Step 5:** Commit `feat(cloud): sign-in session, sync API and background sync`.

### Task 6: Frontend sign-in and sync control

**Files:**
- Create: `frontend/src/lib/firebase.ts`, `frontend/src/components/CloudSync.tsx`, `frontend/src/components/CloudSync.test.tsx`
- Modify:
  - `frontend/package.json`: add `firebase` ^13;
  - `frontend/src/api.ts` and `types.ts`: add the `CloudStatus` type and `cloudStatus`, `cloudConnect`, `cloudDisconnect` and `cloudSync`;
  - `frontend/src/App.tsx`: render `<CloudSync />` at the end of the nav;
  - `frontend/src/styles.css`.

**Interfaces:**
- Consumes: `/api/cloud/*` from Task 5.
- Produces: `signInWithGoogle(config: FirebaseWebConfig): Promise<{idToken, refreshToken}>`. Firebase is imported lazily; the function signs out locally after handing the tokens over, as mequizme does.
- `CloudSync({ signIn = signInWithGoogle, hostname = location.hostname })` shows these states:
  - not configured: renders nothing;
  - configured but not connected: a "Sign in to sync" button. On `127.0.0.1` it instead shows the text "Open localhost:8000 to sign in" with a link to `http://localhost:<port><path>`.
  - connected: a status line ("Synced 3 min ago" / "Syncing…" / "Sync failed"), the dirty count ("2 to upload"), a "Sync now" button and a "Sign out" button.
- After any successful sync, invalidate every query except `cloud-status`.

- [ ] **Step 1:** Write the failing tests in `CloudSync.test.tsx`, mocking `fetch`:
  - renders nothing when `configured: false`;
  - shows the localhost hint on `hostname="127.0.0.1"`;
  - "Sign in to sync" calls `signIn` with the firebase config from the status, then POSTs `/api/cloud/session` and then `/api/cloud/sync`;
  - the connected state shows "2 to upload" and "Sync now" POSTs `/api/cloud/sync`;
  - a 401 from sync shows the error text in a `role="alert"`.
- [ ] **Step 2:** Run `cd frontend; npx vitest run src/components/CloudSync.test.tsx`. Expected: fail.
- [ ] **Step 3:** Implement it, then `npm install firebase@^13`.
- [ ] **Step 4:** Run `npm test` (all pass) and `npm run build` (OK; firebase must be in a separate lazy chunk, so check that the `dist/assets` main chunk has no "firebase/auth" by grepping for `signInWithPopup` in the entry chunk), then `npm run e2e` (passes; the cloud is not configured, so nothing renders).
- [ ] **Step 5:** Commit `feat(frontend): Google sign-in and sync control`.

### Task 7: Env loading, Dockerfile and render_env

**Files:**
- Create: `Dockerfile`, `.dockerignore`, `scripts/render_env.py`, `backend/tests/test_server.py`
- Modify: `backend/app/server.py`

**Interfaces:**
- Produces:
  - `load_env_file(path: Path) -> None`, which sets keys not already in `os.environ`. It skips blanks and `#` comments and strips optional quotes.
  - `server_options() -> dict(host, port)`, read from `JOURNAL_HOST`/`JOURNAL_PORT`.
  - `main()` loads `backend/.env`, then calls `uvicorn.run(... **server_options())` and prints `http://localhost:<port>`.
- Dockerfile:
  - stage 1: `node:22-slim`, `npm ci && npm run build` in `frontend/`;
  - stage 2: `python:3.12-slim` + `uv` (`COPY --from=ghcr.io/astral-sh/uv:0.9 /uv /bin/uv`); `uv sync --frozen --no-dev` in `backend/`; copy `content/` and the built `frontend/dist`;
  - env `JOURNAL_HOST=0.0.0.0`, `JOURNAL_PORT=8080`, `JOURNAL_DB=/data/journal.db`, `JOURNAL_ALLOWED_HOSTS=localhost,127.0.0.1`;
  - `VOLUME /data`; `CMD ["uv","run","--no-dev","journal"]`.
- `render_env.py`:
  - reads `terraform -chdir=infra output -json`;
  - merges `JOURNAL_FIREBASE_*` into `backend/.env`, keeping other keys;
  - writes `android/app/google-services.json` only when an `android/app/` folder exists, and otherwise prints where to put it.

- [ ] **Step 1:** Write the failing tests in `test_server.py`:
  - `load_env_file` sets a new key, keeps a pre-set key, ignores comments and strips quotes;
  - `server_options()` defaults to `127.0.0.1:8000` and honors `JOURNAL_HOST=0.0.0.0`, `JOURNAL_PORT=8080`;
  - `render_env.merge_env` keeps unrelated lines and replaces managed keys (import the script by path with `importlib`).
- [ ] **Step 2:** Run `uv run pytest tests/test_server.py -q`. Expected: fail.
- [ ] **Step 3:** Implement it, and write `Dockerfile` and `.dockerignore` (excluding `**/node_modules`, `**/.venv`, `data/`, `infra/`, `**/.env`, `.git`).
- [ ] **Step 4:** Run `uv run pytest -q`. Expected: all pass. Docker isn't installed, so `docker build` is not run; note that in the ledger.
- [ ] **Step 5:** Commit `feat: env file loading, Dockerfile, render_env script`.

### Task 8: Sync contract doc and repo docs

**Files:**
- Create: `docs/sync.md`, `scripts/check_rules.py`
- Modify: `README.md`, `CLAUDE.md`

- [ ] **Step 1:** Write `docs/sync.md`, the contract the Kotlin app follows:
  - conventions;
  - one table per collection (field, type, notes);
  - the merge, push, pull and tombstone rules, exactly as in Global Constraints;
  - cursor handling;
  - account switch;
  - what the phone must do (write `device: "android"`, `syncedAt` as the server timestamp, and conditional writes).
- [ ] **Step 2:** Write `scripts/check_rules.py`. It's a manual check against the live project and uses the stored refresh token from `data/journal.db`:
  - reading `users/someone-else/entries` must give 403;
  - deleting one of your own docs must give 403;
  - reading your own must give 200.

  It prints PASS or FAIL per check.
- [ ] **Step 3:** Update `README.md` (Phase 2 setup, sign-in at localhost, Docker, and the warning that hosting needs a login first) and `CLAUDE.md` (the `app/cloud/` layout, the sync rules, and `infra/`).
- [ ] **Step 4:** Run the full verification: `cd backend; uv run pytest -q`, then `cd frontend; npm test; npm run build; npm run e2e`, then `cd infra; terraform validate`. Expected: all green.
- [ ] **Step 5:** Commit `docs: sync contract, setup and rules check`.

### Task 9: Provision and verify live (needs the user)

This task makes changes outside the repo, so **stop and ask the user before it starts**.

- [ ] The user runs `gcloud auth login` and `gcloud auth application-default login`. These are interactive, so they run them via `! <cmd>`.
- [ ] `gcloud projects create ultimate-journal-<suffix>`, using the id the user confirms.
- [ ] `cd infra; terraform init; terraform plan -var project_id=...`. Expected: only the APIs, the firebase project, the web and android apps, the firestore database, the ruleset and the release.
- [ ] Apply, after the user approves the plan.
- [ ] The user turns on Google sign-in in the Firebase console.
- [ ] `uv run python scripts/render_env.py`, then restart the app, open http://localhost:8000, sign in and click Sync now. The entry docs should appear in the Firestore console.
- [ ] `uv run python scripts/check_rules.py`. Expected: 3× PASS.
