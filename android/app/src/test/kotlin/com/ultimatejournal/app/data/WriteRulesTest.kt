package com.ultimatejournal.app.data

import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteRulesTest {
    private val now = "2026-12-12T10:00:00.000Z"
    private val p1 = Prompt("p1", "one", "morning", "t")
    private val p2 = Prompt("p2", "two", "morning", "t")

    private fun existing(deleted: Boolean = false, fields: String = "{}") = EntryEntity(
        id = "2026-12-12_morning", createdAt = "2026-12-01T00:00:00.000Z", updatedAt = "2026-12-01T00:00:00.000Z",
        deleted = deleted, dirty = false, device = "web", date = "2026-12-12", slot = "morning", mood = 3,
        promptId = "p1", promptText = "one", fields = fields,
    )

    private fun habit(start: String) = HabitEntity(
        id = "h1", createdAt = "2026-12-01T00:00:00.000Z", updatedAt = "2026-12-01T00:00:00.000Z",
        deleted = false, dirty = false, device = "web", name = "Walk", kind = "boolean", unit = null, target = null,
        frequency = "daily", perWeek = null, startDate = start, archived = false, sort = 0,
    )

    @Test fun `entry keeps pinned prompt`() {
        val e = WriteRules.entry(existing(), "2026-12-12", Slot.MORNING, 5, mapOf("answer" to "x"), p2, now)
        assertEquals("p1", e.promptId)
        assertEquals("one", e.promptText)
        assertEquals("2026-12-01T00:00:00.000Z", e.createdAt)
        assertEquals(5, e.mood)
    }

    @Test fun `entry pins suggestion on first save`() {
        val e = WriteRules.entry(null, "2026-12-12", Slot.MORNING, null, mapOf("answer" to "x"), p2, now)
        assertEquals("p2", e.promptId)
        assertEquals("two", e.promptText)
        assertEquals("2026-12-12_morning", e.id)
        assertEquals(now, e.createdAt)
    }

    @Test fun `entry revives deleted with new prompt`() {
        val e = WriteRules.entry(existing(deleted = true), "2026-12-12", Slot.MORNING, null, emptyMap(), p2, now)
        assertEquals("p2", e.promptId)
        assertFalse(e.deleted)
    }

    @Test fun `entry keeps stored mood when mood was not changed`() {
        val e = WriteRules.entry(existing(), "2026-12-12", Slot.MORNING, null, mapOf("answer" to "x"), null, now, moodChanged = false)
        assertEquals(3, e.mood)
        val revived = WriteRules.entry(existing(deleted = true), "2026-12-12", Slot.MORNING, null, emptyMap(), null, now, moodChanged = false)
        assertNull(revived.mood)
        val changed = WriteRules.entry(existing(), "2026-12-12", Slot.MORNING, null, emptyMap(), null, now, moodChanged = true)
        assertNull(changed.mood)
    }

    @Test fun `entry merges fields`() {
        val e = WriteRules.entry(existing(fields = """{"intention":"a"}"""), "2026-12-12", Slot.MORNING, null,
            mapOf("answer" to "b"), null, now)
        assertTrue(e.fields.contains("\"intention\":\"a\""))
        assertTrue(e.fields.contains("\"answer\":\"b\""))
    }

    @Test fun `checkin before start moves start_date`() {
        val (c, h) = WriteRules.checkin(habit("2026-12-10"), "2026-12-08", 1.0, now)
        assertEquals("h1_2026-12-08", c.id)
        assertEquals("2026-12-08", h!!.startDate)
        assertTrue(h.dirty)
        assertEquals(now, h.updatedAt)
    }

    @Test fun `checkin on or after start leaves habit alone`() {
        assertNull(WriteRules.checkin(habit("2026-12-10"), "2026-12-10", 1.0, now).second)
        assertNull(WriteRules.checkin(habit("2026-12-10"), "2026-12-11", 1.0, now).second)
    }

    @Test fun `every write stamps android dirty`() {
        val e = WriteRules.entry(null, "2026-12-12", Slot.EVENING, null, emptyMap(), p1, now)
        val (c, h) = WriteRules.checkin(habit("2026-12-10"), "2026-12-08", 2.0, now)
        val t = WriteRules.thoughtRecord(null, ThoughtInput("2026-12-12", null, "s", "a", emptyList(), emptyList(), "", "", ""), now) { "id1" }
        assertEquals("id1", t.id)
        for ((dev, dirty, del, upd) in listOf(
            listOf(e.device, e.dirty, e.deleted, e.updatedAt), listOf(c.device, c.dirty, c.deleted, c.updatedAt),
            listOf(h!!.device, h.dirty, h.deleted, h.updatedAt), listOf(t.device, t.dirty, t.deleted, t.updatedAt),
        )) {
            assertEquals("android", dev); assertEquals(true, dirty); assertEquals(false, del); assertEquals(now, upd)
        }
    }
}
