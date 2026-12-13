package com.ultimatejournal.app.notify

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ultimatejournal.app.MainActivity
import com.ultimatejournal.app.core.Dates
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.data.JournalDao
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun dao(): JournalDao
        fun scheduler(): ReminderScheduler
    }

    override fun onReceive(context: Context, intent: Intent) {
        val slot = Slot.entries.firstOrNull { it.key == intent.getStringExtra(ReminderScheduler.EXTRA_SLOT) } ?: return
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val today = Dates.today(Clock.systemDefaultZone())
                val exists = deps.dao().entryOnce("${today}_${slot.key}")?.deleted == false
                if (ReminderLogic.shouldNotify(exists)) notify(context, slot)
            } finally {
                deps.scheduler().schedule(slot)
                pending.finish()
            }
        }
    }

    private fun notify(context: Context, slot: Slot) {
        val granted = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SLOT, slot.key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val content = PendingIntent.getActivity(
            context,
            if (slot == Slot.MORNING) 11 else 12,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (slot == Slot.MORNING) "Morning check-in" else "Evening check-in"
        val text = if (slot == Slot.MORNING) "Set your intention for the day." else "Take a minute to reflect on today."
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(content)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(if (slot == Slot.MORNING) 1 else 2, notification)
    }

    companion object {
        const val CHANNEL_ID = "reminders"
    }
}
