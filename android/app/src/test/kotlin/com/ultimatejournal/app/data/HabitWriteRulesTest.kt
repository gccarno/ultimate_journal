package com.ultimatejournal.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitWriteRulesTest {
    private val now = "2026-12-19T10:00:00.000Z"
    private val good = HabitInput("Read", "numeric", "pages", 10.0, "weekly", 3, "good", "blue")

    private fun stored(color: String? = null) = HabitEntity(
        id = "h1", createdAt = "2026-12-01T00:00:00.000Z", updatedAt = "2026-12-01T00:00:00.000Z",
        deleted = false, dirty = false, device = "web", name = "Walk", kind = "boolean", unit = null, target = null,
        frequency = "daily", perWeek = null, startDate = "2026-12-01", archived = false, sort = 2, color = color,
    )

    @Test fun `new habit is stamped and starts today`() {
        val h = WriteRules.newHabit(good.copy(name = "  Read "), "2026-12-19", now) { "id1" }
        assertEquals("id1", h.id)
        assertEquals("Read", h.name)
        assertEquals("2026-12-19", h.startDate)
        assertEquals(now, h.createdAt); assertEquals(now, h.updatedAt)
        assertTrue(h.dirty); assertFalse(h.deleted); assertFalse(h.archived)
        assertEquals("android", h.device)
        assertEquals(3, h.perWeek); assertEquals("blue", h.color)
    }

    @Test fun `a boolean or daily habit drops fields that do not apply`() {
        val h = WriteRules.newHabit(good.copy(kind = "boolean", frequency = "daily"), "2026-12-19", now) { "id1" }
        assertNull(h.target); assertNull(h.unit); assertNull(h.perWeek)
        val blankUnit = WriteRules.newHabit(good.copy(unit = "  "), "2026-12-19", now) { "id1" }
        assertNull(blankUnit.unit)
    }

    @Test fun `checks match the web`() {
        assertEquals("Give the habit a name", WriteRules.habitError(good.copy(name = " ")))
        assertEquals("A target must be more than 0", WriteRules.habitError(good.copy(target = 0.0)))
        assertNull(WriteRules.habitError(good.copy(target = 0.0, polarity = "bad", perWeek = 0)))
        assertNull(WriteRules.habitError(good.copy(target = null)))
        assertEquals("A limit can't be negative", WriteRules.habitError(good.copy(target = -1.0, polarity = "bad", perWeek = 1)))
        assertEquals("Times per week must be 1-7", WriteRules.habitError(good.copy(perWeek = 0)))
        assertEquals("Slip days per week must be 0-6", WriteRules.habitError(good.copy(polarity = "bad", perWeek = 7)))
        assertEquals("Pick how many days a week", WriteRules.habitError(good.copy(perWeek = null)))
        assertNull(WriteRules.habitError(good.copy(frequency = "daily", perWeek = null)))
        assertEquals("Unknown color", WriteRules.habitError(good.copy(color = "mauve")))
        assertThrows(IllegalArgumentException::class.java) { WriteRules.newHabit(good.copy(name = ""), "2026-12-19", now) { "x" } }
    }

    @Test fun `edit keeps kind, start, sort and created_at`() {
        val h = WriteRules.editHabit(stored(), good.copy(kind = "numeric", polarity = "bad", perWeek = 2, target = null), now)
        assertEquals("boolean", h.kind)
        assertNull(h.target); assertNull(h.unit)
        assertEquals("2026-12-01", h.startDate); assertEquals(2, h.sort)
        assertEquals("2026-12-01T00:00:00.000Z", h.createdAt)
        assertEquals(now, h.updatedAt); assertTrue(h.dirty); assertEquals("android", h.device)
        assertEquals("Read", h.name); assertEquals("bad", h.polarity); assertEquals(2, h.perWeek)
    }

    @Test fun `edit keeps a stored color from a newer version`() {
        val input = good.copy(kind = "boolean", color = "sunset")
        assertEquals("sunset", WriteRules.editHabit(stored(color = "sunset"), input, now).color)
        assertThrows(IllegalArgumentException::class.java) { WriteRules.editHabit(stored(color = "blue"), input, now) }
    }

    @Test fun `archive and delete are soft`() {
        val a = WriteRules.archiveHabit(stored(), true, now)
        assertTrue(a.archived); assertEquals(now, a.updatedAt); assertTrue(a.dirty)
        val d = WriteRules.deleteHabit(stored(), now)
        assertTrue(d.deleted); assertTrue(d.dirty); assertEquals(now, d.updatedAt); assertEquals("Walk", d.name)
    }
}
