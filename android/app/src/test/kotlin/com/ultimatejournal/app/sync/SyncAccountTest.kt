package com.ultimatejournal.app.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncAccountTest {
    private val local = FakeLocalStore()
    private val remote = FakeRemoteStore()
    private val engine = SyncEngine(local, remote)

    private fun habit(id: String) = mapOf(
        "id" to id, "created_at" to "2026-01-01T00:00:00.000Z", "updated_at" to "2026-02-01T00:00:00.000Z",
        "device" to "android", "name" to "run", "kind" to "boolean", "frequency" to "daily", "start_date" to "2026-01-01",
    )

    // M1: a worker run for a different account than the last-synced one forgets sync state first.
    @Test fun workerRunForNewAccountResetsSyncState() = runBlocking {
        local.metas[SyncEngine.ACCOUNT_KEY] = "a"
        local.metas["cursor.habits"] = "2026-03-01T00:00:00.000Z"
        local.put("habits", habit("h1"), dirty = false)
        syncAccount(engine, "b", 1, { 0 })
        assertEquals("b", local.metas[SyncEngine.ACCOUNT_KEY])
        // h1 was re-marked dirty and pushed to b's collection.
        assertEquals("run", remote.doc("habits", "h1")?.get("name"))
    }

    @Test fun workerRunForSameAccountKeepsCursors() = runBlocking {
        local.metas[SyncEngine.ACCOUNT_KEY] = "a"
        local.put("habits", habit("h1"), dirty = false)
        syncAccount(engine, "a", 1, { 0 })
        assertNull(remote.doc("habits", "h1"))
    }
}
