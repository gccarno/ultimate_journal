package com.ultimatejournal.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Derived from the CSS variables in frontend/src/styles.css (:root = dawn, [data-light="dusk"]).
val DawnColors: ColorScheme = lightColorScheme(
    primary = Color(0xFFC98A12), onPrimary = Color(0xFFFFFFFF), // --accent, --accent-ink
    secondary = Color(0xFF4E8B6A), onSecondary = Color(0xFFFFFFFF), // --met
    tertiary = Color(0xFF2F6FB0), // --focus
    background = Color(0xFFEEF2F5), onBackground = Color(0xFF1D2B36), // --bg, --ink
    surface = Color(0xFFF8FAFB), onSurface = Color(0xFF1D2B36), // --surface, --ink
    surfaceVariant = Color(0xFFE3E9EE), onSurfaceVariant = Color(0xFF52616D), // --ink-soft
    outline = Color(0xFF52616D), outlineVariant = Color(0xFFD3DCE3), // --line
    error = Color(0xFFB3412E), onError = Color(0xFFFFFFFF), // --danger
    // Containers (FAB, nav bar indicator, chips) and surface containers (nav bar, cards): an amber tint of --accent
    // and --surface, so Material's default lavender never shows.
    primaryContainer = Color(0xFFF6E7C8), onPrimaryContainer = Color(0xFF4A3200),
    secondaryContainer = Color(0xFFF6E7C8), onSecondaryContainer = Color(0xFF4A3200),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF8FAFB),
    surfaceContainer = Color(0xFFF8FAFB), surfaceContainerHigh = Color(0xFFF1F4F7),
    surfaceContainerHighest = Color(0xFFE3E9EE),
)

val DuskColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF9FB4FF), onPrimary = Color(0xFF141833),
    secondary = Color(0xFF7FC29B), onSecondary = Color(0xFF141833),
    tertiary = Color(0xFFC6D2FF),
    background = Color(0xFF1E2340), onBackground = Color(0xFFE6E4F0),
    surface = Color(0xFF262C4F), onSurface = Color(0xFFE6E4F0),
    surfaceVariant = Color(0xFF2E3560), onSurfaceVariant = Color(0xFFA9ABC6),
    outline = Color(0xFFA9ABC6), outlineVariant = Color(0xFF3A4170),
    error = Color(0xFFFF9A85), onError = Color(0xFF3A1008),
    primaryContainer = Color(0xFF3A4378), onPrimaryContainer = Color(0xFFE6E4F0),
    secondaryContainer = Color(0xFF3A4378), onSecondaryContainer = Color(0xFFE6E4F0),
    surfaceContainerLowest = Color(0xFF1A1F3A), surfaceContainerLow = Color(0xFF232948),
    surfaceContainer = Color(0xFF262C4F), surfaceContainerHigh = Color(0xFF2B3257),
    surfaceContainerHighest = Color(0xFF2E3560),
)
