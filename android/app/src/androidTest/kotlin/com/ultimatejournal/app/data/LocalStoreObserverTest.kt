package com.ultimatejournal.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** C2: rows written through the raw-SQL sync store must reach Room flows that the screens collect. */
class LocalStoreObserverTest {
    private lateinit var db: JournalDatabase
    private lateinit var store: LocalStore

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java).build()
        store = RoomLocalStore(db)
    }

    @After fun tearDown() = db.close()

    private fun habitRow(id: String) = mapOf(
        "id" to id, "created_at" to "2026-01-01T00:00:00.000Z", "updated_at" to "2026-02-01T00:00:00.000Z",
        "deleted" to false, "device" to "web", "name" to "run", "kind" to "boolean", "frequency" to "daily",
        "start_date" to "2026-01-01", "archived" to false, "sort" to 0,
    )

    @Test fun pulledHabitReachesActiveHabitsFlow() = runBlocking {
        val dao = db.dao()
        val seen = async { withTimeout(5_000) { dao.activeHabits().first { it.isNotEmpty() } } }
        yield()
        store.applyIfNewer("habits", habitRow("h1"))
        assertEquals("h1", seen.await().single().id)
    }

    @Test fun pulledHabitReachesFlowStartedRightBeforeEveryWrite() = runBlocking {
        val dao = db.dao()
        repeat(20) { i ->
            val id = "h$i"
            val seen = async { withTimeout(5_000) { dao.activeHabits().first { rows -> rows.any { it.id == id } } } }
            yield()
            store.applyIfNewer("habits", habitRow(id))
            seen.await()
        }
    }

    @Test fun clearDirtyReachesPendingCountFlow() = runBlocking {
        val dao = db.dao()
        dao.upsert(
            EntryEntity("2026-12-12_morning", "2026-12-01T00:00:00.000Z", "2026-12-05T00:00:00.000Z", false, true,
                "android", "2026-12-12", "morning", null, null, null, "{}"),
        )
        assertEquals(1, dao.pendingCount().first())
        val seen = async { withTimeout(5_000) { dao.pendingCount().first { it == 0 } } }
        yield()
        store.clearDirty("entries", "2026-12-12_morning", "2026-12-05T00:00:00.000Z")
        assertEquals(0, seen.await())
    }
}
