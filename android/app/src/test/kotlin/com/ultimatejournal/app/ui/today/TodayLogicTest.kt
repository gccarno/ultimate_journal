package com.ultimatejournal.app.ui.today

import com.ultimatejournal.app.data.HabitEntity
import com.ultimatejournal.app.data.HabitRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
