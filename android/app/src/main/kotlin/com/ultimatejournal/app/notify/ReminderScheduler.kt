package com.ultimatejournal.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.ultimatejournal.app.core.Slot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: ReminderPrefs,
) {
    private val alarms get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleAll() = Slot.entries.forEach(::schedule)

    fun schedule(slot: Slot) {
        val pending = pendingIntent(slot)
        if (!prefs.enabled) {
            alarms.cancel(pending)
            return
        }
        val at = ReminderLogic.nextTrigger(ZonedDateTime.now(ZoneId.systemDefault()), prefs.time(slot))
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending)
    }

    private fun pendingIntent(slot: Slot): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_SLOT, slot.key)
        return PendingIntent.getBroadcast(
            context,
            if (slot == Slot.MORNING) 1 else 2,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val EXTRA_SLOT = "slot"
    }
}
