package com.ultimatejournal.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Habit swatches, copied from `--habit-<name>` in frontend/src/styles.css (validated there for both lights).
 * Names match backend `app.core.habits.SWATCHES`.
 */
object HabitColors {
    private val dawn = mapOf(
        "green" to Color(0xFF008A17), "red" to Color(0xFFEC4647), "amber" to Color(0xFFF2A600),
        "blue" to Color(0xFF257DE0), "teal" to Color(0xFF00B894), "purple" to Color(0xFF6A4CE2),
        "pink" to Color(0xFFEE7FAC), "slate" to Color(0xFF5A6B80),
    )
    private val dusk = mapOf(
        "green" to Color(0xFF178A31), "red" to Color(0xFFF06A6A), "amber" to Color(0xFFB89400),
        "blue" to Color(0xFF338CED), "teal" to Color(0xFF00A888), "purple" to Color(0xFF9887EF),
        "pink" to Color(0xFFE24D8B), "slate" to Color(0xFF8E9BB0),
    )

    /** The swatch a habit shows: its chosen color, or green for good and red for bad (also for unknown names). */
    fun resolve(polarity: String, color: String?): String =
        color?.takeIf { it in dawn } ?: if (polarity == "bad") "red" else "green"

    fun of(name: String, dusk: Boolean): Color =
        (if (dusk) this.dusk else dawn)[name] ?: (if (dusk) this.dusk else dawn).getValue("green")
}
