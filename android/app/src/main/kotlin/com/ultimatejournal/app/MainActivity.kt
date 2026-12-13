package com.ultimatejournal.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.ui.navigation.JournalNavGraph
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** From the reminder notification's `slot` extra; picks the initial tab. */
    private var requestedSlot by mutableStateOf<Slot?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestedSlot = slotFrom(intent)
        setContent { JournalNavGraph(requestedSlot) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedSlot = slotFrom(intent)
    }

    private fun slotFrom(intent: Intent?): Slot? = when (intent?.getStringExtra(EXTRA_SLOT)) {
        "morning" -> Slot.MORNING
        "evening" -> Slot.EVENING
        else -> null
    }

    companion object {
        const val EXTRA_SLOT = "slot"
    }
}
