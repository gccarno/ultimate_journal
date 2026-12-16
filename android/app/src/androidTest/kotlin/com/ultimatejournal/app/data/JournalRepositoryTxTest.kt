package com.ultimatejournal.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ultimatejournal.app.core.Slot
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** M2: concurrent read-then-upsert writes to one entry must not lose each other's fields. */
class JournalRepositoryTxTest {
    private lateinit var db: JournalDatabase
    private lateinit var repo: JournalRepository

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, JournalDatabase::class.java).build()
        repo = JournalRepository(db, ContentRepository(ctx), Clock.systemUTC())
    }

    @After fun tearDown() = db.close()

    @Test fun concurrentSavesToOneEntryKeepBothFields() = runBlocking {
        for (day in 1..28) {
            val date = "2026-11-%02d".format(day)
            listOf(
                launch(Dispatchers.IO) { repo.saveEntry(date, Slot.MORNING, null, false, mapOf("intention" to "i"), null) },
                launch(Dispatchers.IO) { repo.saveEntry(date, Slot.MORNING, null, false, mapOf("answer" to "a"), null) },
            ).joinAll()
            val fields = db.dao().entryOnce("${date}_morning")!!.fields
            assertEquals(date, true, fields.contains("\"intention\":\"i\"") && fields.contains("\"answer\":\"a\""))
        }
    }

    /** A deleted entry is hidden, but its version still reaches the Today screen so a clean draft can follow it. */
    @Test fun dayReportsTheVersionOfADeletedEntry() = runBlocking {
        val saved = repo.saveEntry("2026-11-30", Slot.EVENING, 5, true, mapOf("answer" to "a"), null)
        val dayBefore = repo.day("2026-11-30", Slot.EVENING).first()
        assertEquals(saved.updatedAt, dayBefore.entryVersion)
        db.dao().upsert(saved.copy(deleted = true, updatedAt = "2099-01-01T00:00:00.000Z"))
        val day = repo.day("2026-11-30", Slot.EVENING).first()
        assertNull(day.entry)
        assertEquals("2099-01-01T00:00:00.000Z", day.entryVersion)
    }
}
