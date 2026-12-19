package com.ultimatejournal.app.ui.prompts

/** Pure helpers for the Prompts screen (the web's TECHNIQUES and label). */
object PromptLogic {
    val TECHNIQUES = listOf(
        "reframing", "evidence", "decatastrophizing", "gratitude", "values", "behavioral_activation", "self_compassion",
        "problem_solving",
    )

    /** "behavioral_activation" -> "Behavioral activation". */
    fun label(key: String): String = key.replaceFirstChar { it.uppercase() }.replace('_', ' ')

    /** The line under a custom prompt, as on the web: "Evening, values. Paused". */
    fun detail(slot: String, technique: String, active: Boolean): String =
        "${label(slot)}, ${label(technique).lowercase()}${if (active) "" else ". Paused"}"
}
