package com.ultimatejournal.app.ui.today

import com.ultimatejournal.app.data.HabitEntity
import com.ultimatejournal.app.data.HabitRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayLogicTest {
    private fun habit(kind: String, frequency: String, target: Double? = null, unit: String? = null) = HabitEntity(
        id = "h", createdAt = "", updatedAt = "", deleted = false, dirty = false, device = "android",
        name = "H", kind = kind, unit = unit, target = target, frequency = frequency, perWeek = null,
        startDate = "2026-01-01", archived = false, sort = 0,
    )

    @Test fun canGoForward() {
        assertTrue(TodayLogic.canGoForward("2026-12-11", "2026-12-12"))
        assertFalse(TodayLogic.canGoForward("2026-12-12", "2026-12-12"))
        assertFalse(TodayLogic.canGoForward("2026-12-13", "2026-12-12"))
    }

    @Test fun stepperNeverBelowZero() {
        assertEquals(0.0, TodayLogic.stepperNext(0.0, -1.0), 0.0)
        assertEquals(1.0, TodayLogic.stepperNext(null, 1.0), 0.0)
        assertEquals(4.0, TodayLogic.stepperNext(5.0, -1.0), 0.0)
    }

    @Test fun habitLabels() {
        assertEquals("streak 4", TodayLogic.habitLabel(HabitRow(habit("boolean", "daily"), 1.0, 4, 0 to 0)))
        assertEquals("3/5 this week", TodayLogic.habitLabel(HabitRow(habit("boolean", "weekly"), null, 0, 3 to 5)))
        assertEquals("5/8 glasses", TodayLogic.habitLabel(HabitRow(habit("numeric", "daily", 8.0, "glasses"), 5.0, 2, 0 to 0)))
        assertEquals("2.5/8 glasses", TodayLogic.habitLabel(HabitRow(habit("numeric", "daily", 8.0, "glasses"), 2.5, 2, 0 to 0)))
    }

    private val k = "2026-12-11_morning"

    @Test fun staleDayForAnotherKeyNeverSeeds() {
        assertNull(TodayLogic.seed(null, k, "2026-12-12_morning", 7, mapOf("intention" to "x"), "morning"))
    }

    @Test fun matchingDaySeedsFromStoredEntry() {
        val d = TodayLogic.seed(null, k, k, 7, mapOf("intention" to "x"), "morning")!!
        assertEquals(7, d.mood)
        assertEquals(mapOf("intention" to "x", "answer" to ""), d.fields)
        assertFalse(d.touched)
    }

    @Test fun untouchedDraftReseedsWhenEntryArrives() {
        val blank = TodayLogic.seed(null, k, k, null, emptyMap(), "morning")!!
        val later = TodayLogic.seed(blank, k, k, 5, mapOf("answer" to "hi"), "morning")!!
        assertEquals(5, later.mood)
        assertEquals("hi", later.fields["answer"])
    }

    @Test fun touchedDraftIsNotReseeded() {
        val edited = TodayLogic.seed(null, k, k, null, emptyMap(), "morning")!!.withField("intention", "mine")
        assertNull(TodayLogic.seed(edited, k, k, 5, mapOf("intention" to "other"), "morning"))
    }

    @Test fun savePayloadHasOnlyTouchedKeysAndKeepsStoredMood() {
        val d = TodayLogic.seed(null, k, k, 4, mapOf("intention" to "old", "answer" to "old"), "morning")!!
            .withField("answer", "new")
        assertEquals(6 to mapOf("answer" to "new"), TodayLogic.savePayload(d, 6))
        val moody = d.withMood(9)
        assertEquals(9 to mapOf("answer" to "new"), TodayLogic.savePayload(moody, 6))
    }

    @Test fun rolloverMovesOnlyFromOldToday() {
        assertEquals("2026-12-13", TodayLogic.rollover("2026-12-12", "2026-12-12", "2026-12-13"))
        assertEquals("2026-12-10", TodayLogic.rollover("2026-12-10", "2026-12-12", "2026-12-13"))
    }
}
