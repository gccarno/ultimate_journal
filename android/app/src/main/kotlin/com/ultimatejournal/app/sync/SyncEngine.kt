package com.ultimatejournal.app.sync

import com.ultimatejournal.app.data.LocalStore
import java.util.logging.Logger

data class SyncReport(val pushed: Map<String, Int>, val pulled: Map<String, Int>)

/** Two-way merge between [LocalStore] and [RemoteStore]; behaves like backend/app/cloud/sync.py (docs/sync.md). */
class SyncEngine(private val local: LocalStore, private val remote: RemoteStore) {
    private val log = Logger.getLogger("SyncEngine")

    /** Forget sync state when the signed-in account differs from the last-synced one. */
    suspend fun onSignedIn(uid: String) {
        if (local.meta(ACCOUNT_KEY) != uid) local.forgetSyncState()
        local.setMeta(ACCOUNT_KEY, uid)
    }

    suspend fun syncOnce(uid: String): SyncReport {
        val pushed = LinkedHashMap<String, Int>()
        val pulled = LinkedHashMap<String, Int>()
        for (table in Mapping.order) pushed[table] = push(uid, table)
        for (table in Mapping.order) pulled[table] = pull(uid, table)
        return SyncReport(pushed, pulled)
    }

    private suspend fun push(uid: String, table: String): Int {
        val coll = Mapping.collection(table)
        var written = 0
        for (row in local.dirtyRows(table)) {
            val id = row["id"] as String
            val updatedAt = row["updated_at"] as String
            when (val outcome = remote.pushIfNewer(uid, coll, id, Mapping.toDoc(table, row))) {
                PushOutcome.Written -> { local.clearDirty(table, id, updatedAt); written++ }
                PushOutcome.Same -> local.clearDirty(table, id, updatedAt)
                is PushOutcome.RemoteNewer -> {
                    val parsed = parse(table, id, outcome.fields)
                    if (parsed != null) local.applyIfNewer(table, parsed)
                }
            }
        }
        return written
    }

    private suspend fun pull(uid: String, table: String): Int {
        val coll = Mapping.collection(table)
        val key = CURSOR + coll
        val docs = remote.pullSince(uid, coll, local.meta(key)?.let(Cursor::decode))
        if (docs.isEmpty()) return 0
        var count = 0
        for (doc in docs) {
            val parsed = parse(table, doc.id, doc.fields)
            if (parsed != null && local.applyIfNewer(table, parsed)) count++
        }
        local.setMeta(key, docs.last().syncedAt.encode())
        return count
    }

    private fun parse(table: String, id: String, fields: Map<String, Any?>): Map<String, Any?>? = try {
        Mapping.fromDoc(table, fields)
    } catch (e: IllegalArgumentException) {
        log.warning("skipping malformed $table doc $id: ${e.message}")
        null
    }

    companion object {
        const val ACCOUNT_KEY = "account.uid"
        const val CURSOR = "cursor."
    }
}
