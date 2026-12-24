package com.ultimatejournal.app.ui.theme

import androidx.compose.ui.graphics.Color

/** Chart series colors, copied from `--series-*` in frontend/src/styles.css (checked with the dataviz validator). */
object SeriesColors {
    fun morning(dusk: Boolean) = if (dusk) Color(0xFFC98A1E) else Color(0xFFB26B00)
    fun evening(dusk: Boolean) = if (dusk) Color(0xFF7B91E8) else Color(0xFF4A5FC8)
}
