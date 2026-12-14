package com.ultimatejournal.app.sync

import com.ultimatejournal.app.core.Timestamps
import com.ultimatejournal.app.data.JournalDao
import com.ultimatejournal.app.data.LocalStore
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

data class SyncLine(val text: String = "", val error: String? = null)

/** Last-sync bookkeeping, stored in `sync_meta`. */
@Singleton
class SyncStatus @Inject constructor(
    private val local: LocalStore,
    private val dao: JournalDao,
    private val clock: Clock,
) {
    /** Number of rows (all tables) waiting to be pushed. */
    val pending: Flow<Int> = dao.pendingCount()

    suspend fun pendingNow(): Int = pendingOnce()

    private val pendingOnce: suspend () -> Int = { dao.pendingCountOnce() }

    suspend fun lastSync(): String? = local.meta(LAST_SYNC)

    suspend fun lastError(): String? = local.meta(LAST_ERROR)?.ifEmpty { null }

    suspend fun recordSuccess() {
        local.setMeta(LAST_SYNC, Timestamps.now(clock))
        local.setMeta(LAST_ERROR, "")
    }

    suspend fun recordError(message: String) = local.setMeta(LAST_ERROR, message)

    companion object {
        const val LAST_SYNC = "status.lastSync"
        const val LAST_ERROR = "status.lastError"

        /** The Settings status line: "Syncing..." while work runs, else the last-sync text and error. */
        fun line(lastSync: String?, error: String?, now: Instant, running: Boolean): SyncLine =
            SyncLine(if (running) "Syncing..." else describe(lastSync, now), error)

        fun describe(lastSync: String?, now: Instant): String {
            if (lastSync == null) return "Never synced"
            val then = Instant.parse(lastSync)
            val age = Duration.between(then, now)
            return when {
                age.toMinutes() < 1 -> "Synced just now"
                age.toMinutes() < 60 -> "Synced ${age.toMinutes()} min ago"
                age.toHours() < 24 -> "Synced ${age.toHours()} h ago"
                else -> "Synced on ${lastSync.substring(0, 10)}"
            }
        }
    }
}
