package com.ultimatejournal.app.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {
    private val local = FakeLocalStore()
    private val remote = FakeRemoteStore()
    private val engine = SyncEngine(local, remote)

    private fun habit(id: String, at: String, name: String = "run", start: String = "2026-01-01") = mapOf(
        "id" to id, "created_at" to "2026-01-01T00:00:00.000Z", "updated_at" to at, "device" to "android",
        "name" to name, "kind" to "boolean", "frequency" to "daily", "start_date" to start,
    )

    private fun habitDoc(id: String, at: String, name: String = "run", start: String = "2026-01-01") =
        Mapping.toDoc("habits", Schema0.full("habits", habit(id, at, name, start)))

    private fun dirty(table: String, id: String) = local.tables[table]!![id]!!["dirty"]

    @Test fun pushNewRowWritesAndClearsDirty() = runBlocking {
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z"))
        val report = engine.syncOnce("u")
        assertEquals(1, report.pushed["habits"])
        assertEquals(false, dirty("habits", "h1"))
        assertEquals("run", remote.doc("habits", "h1")!!["name"])
        assertTrue(remote.doc("habits", "h1")!!.containsKey("syncedAt"))
    }

    @Test fun pushOlderRemoteOverwrites() = runBlocking {
        remote.webWrite("habits", "h1", habitDoc("h1", "2026-01-05T00:00:00.000Z", "old"))
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z", "new"))
        engine.syncOnce("u")
        assertEquals("new", remote.doc("habits", "h1")!!["name"])
        assertEquals(false, dirty("habits", "h1"))
    }

    @Test fun pushNewerRemoteAppliesLocally() = runBlocking {
        remote.webWrite("habits", "h1", habitDoc("h1", "2026-03-01T00:00:00.000Z", "web"))
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z", "phone"))
        engine.syncOnce("u")
        assertEquals("web", local.get("habits", "h1")!!["name"])
        assertEquals(false, dirty("habits", "h1"))
        assertEquals("web", remote.doc("habits", "h1")!!["name"])
    }

    @Test fun tieKeepsLocalAndClearsDirty() = runBlocking {
        remote.webWrite("habits", "h1", habitDoc("h1", "2026-02-01T00:00:00.000Z", "web"))
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z", "phone"))
        val report = engine.syncOnce("u")
        assertEquals("phone", local.get("habits", "h1")!!["name"])
        assertEquals(false, dirty("habits", "h1"))
        assertEquals(0, report.pushed["habits"])
        assertEquals("web", remote.doc("habits", "h1")!!["name"])
    }

    @Test fun editDuringPushStaysDirty() = runBlocking {
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z"))
        local.onClearDirty = { t, id -> local.tables[t]!![id]!!["updated_at"] = "2026-02-02T00:00:00.000Z" }
        engine.syncOnce("u")
        assertEquals(true, dirty("habits", "h1"))
    }

    @Test fun failedPushLeavesRowDirtyAndThrows() {
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z"))
        remote.failNextPush = true
        assertThrows(java.io.IOException::class.java) { runBlocking { engine.syncOnce("u") } }
        assertEquals(true, dirty("habits", "h1"))
        assertNull(remote.doc("habits", "h1"))
    }

    @Test fun pullAppliesNewerSkipsOlder() = runBlocking {
        local.put("habits", habit("old", "2026-05-01T00:00:00.000Z", "local"), dirty = false)
        remote.webWrite("habits", "old", habitDoc("old", "2026-04-01T00:00:00.000Z", "stale"))
        remote.webWrite("habits", "new", habitDoc("new", "2026-04-01T00:00:00.000Z", "fresh"))
        val report = engine.syncOnce("u")
        assertEquals(1, report.pulled["habits"])
        assertEquals("local", local.get("habits", "old")!!["name"])
        assertEquals("fresh", local.get("habits", "new")!!["name"])
        assertEquals(false, dirty("habits", "new"))
    }

    @Test fun pullSkipsMalformedDocAndStillAdvancesCursor() = runBlocking {
        remote.webWrite("habits", "bad", mapOf("id" to "bad", "createdAt" to "x"))
        remote.webWrite("habits", "good", habitDoc("good", "2026-04-01T00:00:00.000Z"))
        engine.syncOnce("u")
        assertNull(local.get("habits", "bad"))
        assertEquals("run", local.get("habits", "good")!!["name"])
        assertEquals("1001:0", local.meta("cursor.habits"))
    }

    @Test fun pullWithEqualSyncedAtIsIdempotent() = runBlocking {
        remote.webWrite("habits", "h1", habitDoc("h1", "2026-04-01T00:00:00.000Z"))
        assertEquals(1, engine.syncOnce("u").pulled["habits"])
        val second = engine.syncOnce("u")
        assertEquals(0, second.pulled["habits"])
        assertEquals(false, dirty("habits", "h1"))
    }

    @Test fun habitEditedOnBothSidesWebWins() = runBlocking {
        local.put("habits", habit("h1", "2026-04-01T00:00:00.000Z", start = "2025-12-01"))
        remote.webWrite("habits", "h1", habitDoc("h1", "2026-04-02T00:00:00.000Z", start = "2026-01-01"))
        engine.syncOnce("u")
        assertEquals("2026-01-01", local.get("habits", "h1")!!["start_date"])
        assertEquals("2026-01-01", remote.doc("habits", "h1")!!["startDate"])
    }

    @Test fun habitEditedOnBothSidesPhoneWins() = runBlocking {
        local.put("habits", habit("h1", "2026-04-03T00:00:00.000Z", start = "2025-12-01"))
        remote.webWrite("habits", "h1", habitDoc("h1", "2026-04-02T00:00:00.000Z", start = "2026-01-01"))
        engine.syncOnce("u")
        assertEquals("2025-12-01", local.get("habits", "h1")!!["start_date"])
        assertEquals("2025-12-01", remote.doc("habits", "h1")!!["startDate"])
    }

    @Test fun accountSwitchClearsCursorsAndMarksDirty() = runBlocking {
        engine.onSignedIn("a")
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z"), dirty = false)
        local.setMeta("cursor.habits", "5:0")
        engine.onSignedIn("b")
        assertNull(local.meta("cursor.habits"))
        assertEquals(true, dirty("habits", "h1"))
        assertEquals("b", local.meta("account.uid"))
    }

    @Test fun sameAccountKeepsCursors() = runBlocking {
        engine.onSignedIn("a")
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z"), dirty = false)
        local.setMeta("cursor.habits", "5:0")
        engine.onSignedIn("a")
        assertEquals("5:0", local.meta("cursor.habits"))
        assertEquals(false, dirty("habits", "h1"))
    }

    @Test fun orderIsHabitsFirst() = runBlocking {
        local.put("habits", habit("h1", "2026-02-01T00:00:00.000Z"))
        local.put("checkins", mapOf("id" to "h1_2026-02-01", "created_at" to "a", "updated_at" to "2026-02-01T00:00:00.000Z",
            "habit_id" to "h1", "date" to "2026-02-01", "value" to 1.0))
        engine.syncOnce("u")
        assertEquals(listOf("habits/h1", "checkins/h1_2026-02-01"), remote.pushCalls)
        assertEquals(listOf("habits", "prompts", "entries", "checkins", "thought_records", "worksheets", "quotes"), Mapping.order)
    }

    @Test fun cursorRoundTrip() {
        assertEquals(Cursor(12, 345), Cursor.decode(Cursor(12, 345).encode()))
        assertTrue(Cursor(1, 5) < Cursor(1, 6))
        assertFalse(Cursor(2, 0) < Cursor(1, 9))
    }
}

/** Fill schema defaults the way a stored row would have them. */
private object Schema0 {
    fun full(table: String, row: Map<String, Any?>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for ((c, d) in com.ultimatejournal.app.data.Schema.columns.getValue(table)) out[c] = row[c] ?: d
        return out
    }
}
