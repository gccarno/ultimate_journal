package com.ultimatejournal.app.data

/**
 * Per-table column defaults used when a synced row lacks a column (mirrors backend/app/cloud/mapping.py COLUMNS,
 * fixtures/mapping.json). Local-only `dirty` is excluded. [REQUIRED] marks columns that have no default.
 */
object Schema {
    val REQUIRED: Any = object {
        override fun toString() = "__required__"
    }

    private val common: Map<String, Any?> = mapOf(
        "id" to REQUIRED, "created_at" to REQUIRED, "updated_at" to REQUIRED, "deleted" to 0, "device" to "web",
    )

    val columns: Map<String, Map<String, Any?>> = mapOf(
        "entries" to common + mapOf(
            "date" to REQUIRED, "slot" to REQUIRED, "mood" to null, "prompt_id" to null, "prompt_text" to null,
            "fields" to "{}",
        ),
        "habits" to common + mapOf(
            "name" to REQUIRED, "kind" to REQUIRED, "unit" to null, "target" to null, "frequency" to REQUIRED,
            "per_week" to null, "start_date" to REQUIRED, "archived" to 0, "sort" to 0,
            "polarity" to "good", "color" to null,
        ),
        "checkins" to common + mapOf("habit_id" to REQUIRED, "date" to REQUIRED, "value" to REQUIRED),
        "thought_records" to common + mapOf(
            "entry_id" to null, "date" to REQUIRED, "situation" to "", "automatic_thought" to REQUIRED,
            "emotions" to "[]", "distortions" to "[]", "evidence_for" to "", "evidence_against" to "",
            "balanced_thought" to "",
        ),
        "prompts" to common + mapOf(
            "text" to REQUIRED, "slot" to REQUIRED, "technique" to REQUIRED, "active" to 1,
        ),
        "worksheets" to common + mapOf(
            "entry_id" to null, "date" to REQUIRED, "template_id" to REQUIRED, "answers" to "{}",
        ),
        "quotes" to common + mapOf(
            "text" to REQUIRED, "author" to "", "slot" to REQUIRED, "active" to 1, "start_date" to REQUIRED,
        ),
    )

    /** Columns read back as Boolean (stored 0/1). */
    val booleans: Set<String> = setOf("deleted", "dirty", "archived", "active")
}
