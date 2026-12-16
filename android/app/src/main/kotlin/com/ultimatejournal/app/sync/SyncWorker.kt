package com.ultimatejournal.app.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.ultimatejournal.app.auth.AuthRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val auth: AuthRepository,
    private val engine: SyncEngine,
    private val status: SyncStatus,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uid = auth.user.value?.uid ?: return Result.success()
        return try {
            mutex.withLock { syncAccount(engine, uid, MAX_PASSES, status::pendingNow) }
            status.recordSuccess()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status.recordError(e.message ?: e.javaClass.simpleName)
            if (isTransient(e)) Result.retry() else Result.failure()
        }
    }

    private fun isTransient(e: Throwable): Boolean = when (e) {
        is IOException, is FirebaseNetworkException -> true
        is FirebaseFirestoreException -> e.code in TRANSIENT
        else -> e.cause?.let(::isTransient) ?: false
    }

    companion object {
        const val MAX_PASSES = 3
        private val mutex = Mutex()
        private val TRANSIENT = setOf(
            Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED, Code.ABORTED, Code.RESOURCE_EXHAUSTED, Code.CANCELLED,
        )
    }
}

/**
 * One worker run for [uid]: first make sure local sync state belongs to this account (no-op for the same uid; covers
 * an account switch that happened outside [AuthRepository.signIn]), then sync until clean.
 */
suspend fun syncAccount(engine: SyncEngine, uid: String, maxPasses: Int, pending: suspend () -> Int) {
    engine.onSignedIn(uid)
    syncUntilClean(maxPasses, pending) { engine.syncOnce(uid) }
}

/** Runs [once], repeating while edits made during the sync left rows dirty, at most [maxPasses] times in total. */
suspend fun syncUntilClean(maxPasses: Int, pending: suspend () -> Int, once: suspend () -> Unit) {
    var passes = 0
    do {
        once()
        passes++
    } while (passes < maxPasses && pending() > 0)
}
