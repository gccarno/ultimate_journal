package com.ultimatejournal.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.ultimatejournal.app.core.Slot

/** The light follows the slot: dawn for morning, dusk (dark) for evening. */
@Composable
fun JournalTheme(slot: Slot, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (slot == Slot.MORNING) DawnColors else DuskColors, content = content)
}
