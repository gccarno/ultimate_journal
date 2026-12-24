package com.ultimatejournal.app.ui.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryLogicTest {
    @Test fun `month bounds cover the whole month`() {
        assertEquals("2026-02-01" to "2026-02-28", HistoryLogic.bounds("2026-02"))
        assertEquals("2028-02-01" to "2028-02-29", HistoryLogic.bounds("2028-02"))
        assertEquals("2026-12-01" to "2026-12-31", HistoryLogic.bounds("2026-12"))
    }

    @Test fun `shift crosses years`() {
        assertEquals("2027-01", HistoryLogic.shift("2026-12", 1))
        assertEquals("2025-12", HistoryLogic.shift("2026-01", -1))
    }

    @Test fun `lead pads to a Monday-first week`() {
        assertEquals(1, HistoryLogic.lead("2026-12")) // 1 Dec 2026 is a Tuesday
        assertEquals(0, HistoryLogic.lead("2026-06")) // 1 Jun 2026 is a Monday
        assertEquals(6, HistoryLogic.lead("2026-11")) // 1 Nov 2026 is a Sunday
    }

    @Test fun `days mark entries, thoughts, mood, today and future`() {
        val days = HistoryLogic.days(
            month = "2026-12",
            today = "2026-12-23",
            entries = listOf(
                EntryMark("2026-12-02", "morning", 3),
                EntryMark("2026-12-02", "evening", 5),
                EntryMark("2026-12-03", "morning", 2),
                EntryMark("2026-12-04", "evening", null),
            ),
            thoughtDates = setOf("2026-12-04"),
        )
        assertEquals(31, days.size)
        val d2 = days[1]
        assertTrue(d2.morning && d2.evening && !d2.thought)
        assertEquals(5, d2.mood) // evening wins
        assertEquals(2, days[2].mood) // morning when there's no evening mood
        assertNull(days[3].mood)
        assertTrue(days[3].thought && days[3].evening && !days[3].morning)
        assertTrue(days[22].isToday)
        assertFalse(days[22].future)
        assertTrue(days[23].future)
        assertEquals(24, days[23].day)
    }

    @Test fun `evening without mood falls back to morning mood`() {
        val d = HistoryLogic.days("2026-12", "2026-12-23",
            listOf(EntryMark("2026-12-05", "morning", 4), EntryMark("2026-12-05", "evening", null)), emptySet())[4]
        assertEquals(4, d.mood)
    }

    @Test fun `label reads like the web`() {
        val days = HistoryLogic.days("2026-12", "2026-12-23",
            listOf(EntryMark("2026-12-02", "morning", 3), EntryMark("2026-12-02", "evening", 5)), setOf("2026-12-02"))
        assertEquals("2026-12-02: morning, evening, thought record, mood 5", HistoryLogic.label(days[1]))
        assertEquals("2026-12-01", HistoryLogic.label(days[0]))
    }

    @Test fun `title names the month`() {
        assertEquals("December 2026", HistoryLogic.title("2026-12", java.util.Locale.US))
    }
}
