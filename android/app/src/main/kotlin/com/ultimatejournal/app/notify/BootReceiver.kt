package com.ultimatejournal.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.EntryPointAccessors

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        EntryPointAccessors.fromApplication(context.applicationContext, ReminderReceiver.Deps::class.java)
            .scheduler().scheduleAll()
    }
}
