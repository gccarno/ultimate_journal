# Infrastructure (Terraform)

Sets up a dedicated Firebase project for Ultimate Journal: the Firestore database, its security
rules, a web app (used only for Google sign-in) and the Android app `com.ultimatejournal.app`.
State is local (`terraform.tfstate`, gitignored).

## First-time setup

1. Create the project: `gcloud projects create ultimate-journal-<suffix>`
   (and link billing only if a later step needs it; Firestore's free tier covers one person).
2. Give Terraform credentials: `gcloud auth application-default login`
3. Apply:
   ```
   terraform init
   terraform apply -var project_id=ultimate-journal-<suffix>
   ```
   (or copy `terraform.tfvars.example` to `terraform.tfvars`).
4. In the Firebase console → Authentication → Sign-in method, enable **Google**.
5. Write the app's config: `cd ../backend && uv run python ../scripts/render_env.py`
6. Restart the app and open **http://localhost:8000** (Firebase allows sign-in from
   `localhost`, not `127.0.0.1`).

## Rules

`firestore.rules`: each user can read, create and update only `users/{uid}/{collection}/{id}`
in the five synced collections. Delete is denied: deleted records stay as `deleted: true` markers.
Check the live rules with `uv run python scripts/check_rules.py`.
