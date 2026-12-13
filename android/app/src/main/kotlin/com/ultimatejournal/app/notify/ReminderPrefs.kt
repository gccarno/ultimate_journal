package com.ultimatejournal.app.notify

import android.content.Context
import com.ultimatejournal.app.core.Slot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderPrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) = prefs.edit().putBoolean("enabled", v).apply()

    fun time(slot: Slot): LocalTime =
        runCatching { LocalTime.parse(prefs.getString(slot.key, null) ?: default(slot)) }
            .getOrElse { LocalTime.parse(default(slot)) }

    fun setTime(slot: Slot, time: LocalTime) {
        prefs.edit().putString(slot.key, time.toString()).apply()
    }

    private fun default(slot: Slot) = if (slot == Slot.MORNING) "07:30" else "21:00"
}
