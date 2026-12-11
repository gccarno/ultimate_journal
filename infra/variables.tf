variable "project_id" {
  description = "Dedicated GCP project for Ultimate Journal (create it first with `gcloud projects create`)."
  type        = string
}

variable "region" {
  type    = string
  default = "us-east4"
}

variable "firestore_location" {
  description = "Firestore location. Immutable once the database exists."
  type        = string
  default     = "us-east4"
}

variable "android_package_name" {
  description = "Package name of the Phase 3 Android companion."
  type        = string
  default     = "com.ultimatejournal.app"
}

variable "android_sha1_hashes" {
  description = "Debug/release signing certificate SHA-1s (needed for Google Sign-In). Find with `gradlew signingReport`."
  type        = list(string)
  default     = []
}
