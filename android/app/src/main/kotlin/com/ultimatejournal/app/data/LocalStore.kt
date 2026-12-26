package com.ultimatejournal.app.data

/** Row-level access for the sync engine. Rows are maps keyed by snake_case column; booleans are Boolean, JSON columns String. */
interface LocalStore {
    suspend fun dirtyRows(table: String): List<Map<String, Any?>>

    suspend fun get(table: String, id: String): Map<String, Any?>?

    /** The backend's `_apply`: upsert only when the remote `updated_at` is strictly newer; sets dirty=0. */
    suspend fun applyIfNewer(table: String, row: Map<String, Any?>): Boolean

    /** Clears dirty only if the row's `updated_at` still equals [updatedAt]. */
    suspend fun clearDirty(table: String, id: String, updatedAt: String)

    suspend fun meta(key: String): String?

    suspend fun setMeta(key: String, value: String)

    /** Deletes `cursor.%` keys and marks every row of the synced tables dirty. */
    suspend fun forgetSyncState()
}
