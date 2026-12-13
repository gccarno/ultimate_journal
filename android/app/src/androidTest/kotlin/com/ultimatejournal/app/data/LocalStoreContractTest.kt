package com.ultimatejournal.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalStoreContractTest {
    private lateinit var db: JournalDatabase
    private lateinit var store: LocalStore

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java).build()
        store = RoomLocalStore(db)
    }

    @After fun tearDown() = db.close()

    private fun entryRow(id: String = "2026-12-12_morning", updatedAt: String, fields: String = "{}") = mapOf(
        "id" to id, "created_at" to "2026-12-01T00:00:00.000Z", "updated_at" to updatedAt, "deleted" to false,
        "device" to "web", "date" to "2026-12-12", "slot" to "morning", "mood" to 4, "prompt_id" to "p1",
        "prompt_text" to "one", "fields" to fields,
    )

    private fun entry(updatedAt: String, dirty: Boolean, fields: String = "{}") = EntryEntity(
        "2026-12-12_morning", "2026-12-01T00:00:00.000Z", updatedAt, false, dirty, "android", "2026-12-12",
        "morning", null, "p1", "one", fields,
    )

    @Test fun applyIfNewerInsertsMissing() = runBlocking {
        assertTrue(store.applyIfNewer("entries", entryRow(updatedAt = "2026-12-05T00:00:00.000Z")))
        val got = store.get("entries", "2026-12-12_morning")!!
        assertEquals(false, got["dirty"])
        assertEquals(4, got["mood"])
    }

    @Test fun applyIfNewerSkipsEqualAndOlder() = runBlocking {
        db.dao().upsert(entry("2026-12-05T00:00:00.000Z", dirty = true, fields = """{"a":"local"}"""))
        assertFalse(store.applyIfNewer("entries", entryRow(updatedAt = "2026-12-05T00:00:00.000Z", fields = """{"a":"eq"}""")))
        assertFalse(store.applyIfNewer("entries", entryRow(updatedAt = "2026-12-04T00:00:00.000Z", fields = """{"a":"old"}""")))
        val got = store.get("entries", "2026-12-12_morning")!!
        assertEquals("""{"a":"local"}""", got["fields"])
        assertEquals(true, got["dirty"])
    }

    @Test fun applyIfNewerReplacesOlderAndClearsDirty() = runBlocking {
        db.dao().upsert(entry("2026-12-05T00:00:00.000Z", dirty = true))
        assertTrue(store.applyIfNewer("entries", entryRow(updatedAt = "2026-12-06T00:00:00.000Z", fields = """{"a":"remote"}""")))
        val got = store.get("entries", "2026-12-12_morning")!!
        assertEquals("""{"a":"remote"}""", got["fields"])
        assertEquals(false, got["dirty"])
        assertEquals("web", got["device"])
    }

    @Test fun clearDirtyOnlyWhenUpdatedAtMatches() = runBlocking {
        db.dao().upsert(entry("2026-12-05T00:00:00.000Z", dirty = true))
        store.clearDirty("entries", "2026-12-12_morning", "2026-12-04T00:00:00.000Z")
        assertEquals(true, store.get("entries", "2026-12-12_morning")!!["dirty"])
        store.clearDirty("entries", "2026-12-12_morning", "2026-12-05T00:00:00.000Z")
        assertEquals(false, store.get("entries", "2026-12-12_morning")!!["dirty"])
    }

    @Test fun forgetSyncStateDropsCursorsAndMarksAllDirty() = runBlocking {
        db.dao().upsert(entry("2026-12-05T00:00:00.000Z", dirty = false))
        store.setMeta("cursor.entries", "x")
        store.setMeta("other", "keep")
        store.forgetSyncState()
        assertNull(store.meta("cursor.entries"))
        assertEquals("keep", store.meta("other"))
        assertEquals(1, store.dirtyRows("entries").size)
    }

    @Test fun dirtyRowsReturnsBooleansAndJsonStrings() = runBlocking {
        db.dao().upsert(entry("2026-12-05T00:00:00.000Z", dirty = true, fields = """{"a":"b"}"""))
        val rows = store.dirtyRows("entries")
        assertEquals(1, rows.size)
        assertEquals(true, rows[0]["dirty"])
        assertEquals(false, rows[0]["deleted"])
        assertEquals("""{"a":"b"}""", rows[0]["fields"])
        assertNull(rows[0]["mood"])
        assertNotNull(rows[0]["prompt_id"])
    }
}
