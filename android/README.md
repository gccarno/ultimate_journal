# Ultimate Journal for Android

Offline-first companion to the web app: Today (morning/evening entries, habit check-offs), Habits (add, edit,
archive, delete, 5-week grid), Prompts (add, edit, pause, delete custom ones), Quotes (the same), History (month calendar; tap a day to open it), thought records, worksheets, reminders, and Firestore sync (contract: `../docs/sync.md`). Kotlin, Compose, Room, Hilt, WorkManager.
Navigation: a bottom bar (Today, Habits, History, More); More holds Prompts, Quotes, Worksheets, Thought records and Settings.
Plan for the remaining web features: `../docs/superpowers/plans/2026-12-19-android-web-parity.md`.

## Build and test

Run from `android/`. Android Studio's bundled JDK is used:

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew assembleDebug
./gradlew testDebugUnitTest            # JVM unit tests, no emulator
./gradlew connectedDebugAndroidTest    # Room contract and migration tests; needs a running emulator
./gradlew --stop                       # free memory afterwards
```

`gradle.properties` sets `-Xmx2048m` because memory is low. Rotation and streak tests read `../fixtures/`.

## Firebase config and signing key

`app/google-services.json` is gitignored and never committed. It comes from the Terraform outputs:

1. Add the debug keystore SHA-1 to `infra/terraform.tfvars` (gitignored) as `android_sha1_hashes = ["..."]`.
   Read it with `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`
   (keytool is in Android Studio's `jbr/bin`).
2. `cd infra && terraform plan -out=tfplan`, review, then `terraform apply tfplan` (only with approval).
3. `cd backend && uv run python ../scripts/render_env.py` writes `backend/.env` and `android/app/google-services.json`.

A new machine has a new debug key: add its SHA-1 the same way, or Google sign-in fails.

## Emulator

- Use a Play-image AVD with enough data space (a 16G data partition worked; a nearly full one could not install the app).
- Add a Google account to the emulator first (Settings, Passwords, passkeys & accounts). Without one, Credential Manager
  reports "No credentials available".
- Install and launch: `./gradlew installDebug`, then `adb shell am start -n com.ultimatejournal.app/.MainActivity`.
- Offline tests: `adb shell cmd connectivity airplane-mode enable` (or `disable`). Edits made offline sync within
  seconds of reconnecting; Settings shows the sync status and pending count.

## Checking sync against the web app

Start the web app with `cd backend && uv run journal` (use `JOURNAL_PORT=8010` if 8000 is taken; Firebase sign-in works
on `localhost` at any port), sign in, click Sync now, and compare. The later `updatedAt` wins on both sides.
`cd backend && uv run python ../scripts/check_rules.py` checks the live security rules.

## Troubleshooting

- Google sign-in fails: the SHA-1 is not registered or `google-services.json` is stale; redo the steps above.
- "No credentials available": no Google account on the emulator.
- Install fails with insufficient storage: use an AVD with a larger data partition.
- Gradle runs out of memory or hangs: `./gradlew --stop` and retry; close other heavy programs.
