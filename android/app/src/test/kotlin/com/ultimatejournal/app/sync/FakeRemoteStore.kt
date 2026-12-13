package com.ultimatejournal.app.sync

class FakeRemoteStore : RemoteStore {
    val collections = mutableMapOf<String, MutableMap<String, Pair<Map<String, Any?>, Cursor>>>()
    var failNextPush = false
    var clock = 1000L
    val pushCalls = mutableListOf<String>()

    private fun tick() = Cursor(clock++, 0)

    private fun coll(name: String) = collections.getOrPut(name) { mutableMapOf() }

    /** A write made by the web app (or any other client): stamps syncedAt with the next server time. */
    fun webWrite(collection: String, id: String, doc: Map<String, Any?>) {
        coll(collection)[id] = doc to tick()
    }

    fun doc(collection: String, id: String): Map<String, Any?>? = collections[collection]?.get(id)?.first

    override suspend fun pullSince(uid: String, collection: String, cursor: Cursor?): List<RemoteDoc> =
        coll(collection).entries
            .filter { cursor == null || it.value.second >= cursor }
            .map { RemoteDoc(it.key, it.value.first, it.value.second) }
            .sortedWith(compareBy<RemoteDoc> { it.syncedAt }.thenBy { it.id })

    override suspend fun pushIfNewer(uid: String, collection: String, id: String, doc: Map<String, Any?>): PushOutcome {
        pushCalls += "$collection/$id"
        if (failNextPush) {
            failNextPush = false
            throw java.io.IOException("network down")
        }
        val existing = coll(collection)[id]?.first
        val remoteAt = existing?.get("updatedAt") as String?
        val mine = doc["updatedAt"] as String
        return when {
            existing == null || remoteAt!! < mine -> {
                coll(collection)[id] = (doc + ("syncedAt" to "server")) to tick()
                PushOutcome.Written
            }
            remoteAt > mine -> PushOutcome.RemoteNewer(existing)
            else -> PushOutcome.Same
        }
    }
}
