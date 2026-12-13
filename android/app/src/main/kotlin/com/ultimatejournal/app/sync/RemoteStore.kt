package com.ultimatejournal.app.sync

/** A Firestore server timestamp (the `syncedAt` field) used as the pull cursor. */
data class Cursor(val seconds: Long, val nanos: Int) : Comparable<Cursor> {
    override fun compareTo(other: Cursor): Int =
        compareValuesBy(this, other, { it.seconds }, { it.nanos })

    fun encode(): String = "$seconds:$nanos"

    companion object {
        fun decode(s: String): Cursor {
            val (sec, nanos) = s.split(":")
            return Cursor(sec.toLong(), nanos.toInt())
        }
    }
}

data class RemoteDoc(val id: String, val fields: Map<String, Any?>, val syncedAt: Cursor)

sealed interface PushOutcome {
    data object Written : PushOutcome
    data object Same : PushOutcome
    data class RemoteNewer(val fields: Map<String, Any?>) : PushOutcome
}

interface RemoteStore {
    /** Docs of users/{uid}/{collection} with syncedAt >= [cursor] (all if null), ascending by syncedAt. */
    suspend fun pullSince(uid: String, collection: String, cursor: Cursor?): List<RemoteDoc>

    /**
     * One transaction: read the doc; if missing or its updatedAt < doc["updatedAt"] (string compare) write
     * doc + syncedAt=serverTimestamp() and return Written; if greater return RemoteNewer(fields); equal is Same.
     * Failures throw.
     */
    suspend fun pushIfNewer(uid: String, collection: String, id: String, doc: Map<String, Any?>): PushOutcome
}
