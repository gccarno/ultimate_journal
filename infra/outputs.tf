output "android_app_id" {
  value = google_firebase_android_app.journal.app_id
}

# Sensitive: contains API keys. scripts/render_env.py writes it to android/app/google-services.json (gitignored).
data "google_firebase_android_app_config" "journal" {
  provider = google-beta
  project  = var.project_id
  app_id   = google_firebase_android_app.journal.app_id
}

output "google_services_json" {
  value     = base64decode(data.google_firebase_android_app_config.journal.config_file_contents)
  sensitive = true
}

data "google_firebase_web_app_config" "journal" {
  provider   = google-beta
  project    = var.project_id
  web_app_id = google_firebase_web_app.journal.app_id
}

# Firebase web config is not secret (it ships in every web page), but the API key is still
# sensitive-flagged so it doesn't print in plan output. scripts/render_env.py consumes this.
output "firebase_web_config" {
  value = {
    apiKey     = data.google_firebase_web_app_config.journal.api_key
    authDomain = data.google_firebase_web_app_config.journal.auth_domain
    projectId  = var.project_id
    appId      = google_firebase_web_app.journal.app_id
  }
  sensitive = true
}
