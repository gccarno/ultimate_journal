package com.ultimatejournal.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class SyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    /** Sync as soon as there is a network, replacing anything queued (including a retry waiting out its backoff). */
    fun now() {
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request(0))
    }

    /** Debounced: keeps an already-queued sync, otherwise runs in 10 s. */
    fun soon() {
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request(10))
    }

    /** Emits whenever the sync work changes state (enqueued, running, finished). */
    fun workInfos(): Flow<List<WorkInfo>> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(WORK_NAME)

    companion object {
        const val WORK_NAME = "sync"
        /** Transient failures retry every 30 s (linear), not with the default exponential backoff of up to 5 h. */
        const val BACKOFF_SECONDS = 30L

        fun request(delaySeconds: Long): OneTimeWorkRequest = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
