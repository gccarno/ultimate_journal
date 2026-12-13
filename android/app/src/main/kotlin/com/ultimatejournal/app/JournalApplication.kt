package com.ultimatejournal.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.notify.ReminderReceiver
import com.ultimatejournal.app.notify.ReminderScheduler
import com.ultimatejournal.app.sync.SyncScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class JournalApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var scheduler: SyncScheduler
    @Inject lateinit var repository: JournalRepository
    @Inject lateinit var reminders: ReminderScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(ReminderReceiver.CHANNEL_ID, "Reminders", NotificationManager.IMPORTANCE_DEFAULT),
        )
        reminders.scheduleAll()
        scheduler.soon()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            repository.localEdits.collect { scheduler.soon() }
        }
    }
}
