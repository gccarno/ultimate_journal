package com.ultimatejournal.app.ui.habits

import com.ultimatejournal.app.data.HabitEntity
import com.ultimatejournal.app.data.HabitRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitLogicTest {
    private fun h(
        kind: String = "boolean", target: Double? = null, unit: String? = null, frequency: String = "daily",
        perWeek: Int? = null, polarity: String = "good", color: String? = null,
    ) = HabitEntity(
        id = "h1", createdAt = "", updatedAt = "", deleted = false, dirty = false, device = "web", name = "Walk",
        kind = kind, unit = unit, target = target, frequency = frequency, perWeek = perWeek, startDate = "2026-12-01",
        archived = false, sort = 0, polarity = polarity, color = color,
    )

    @Test fun `goal text matches the web`() {
        assertEquals("Every day", HabitLogic.goalText(h()))
        assertEquals("3 times a week", HabitLogic.goalText(h(frequency = "weekly", perWeek = 3)))
        assertEquals("1 time a week", HabitLogic.goalText(h(frequency = "weekly", perWeek = 1)))
        assertEquals("10 pages a day", HabitLogic.goalText(h("numeric", 10.0, "pages")))
        assertEquals("2.5 km, 4 times a week", HabitLogic.goalText(h("numeric", 2.5, "km", "weekly", 4)))
        assertEquals("Tracking glasses", HabitLogic.goalText(h("numeric", unit = "glasses")))
        assertEquals("Tracking only", HabitLogic.goalText(h("numeric")))
        assertEquals("Avoid it every day", HabitLogic.goalText(h(polarity = "bad")))
        assertEquals("Avoid it: no slip days", HabitLogic.goalText(h(frequency = "weekly", perWeek = 0, polarity = "bad")))
        assertEquals("Avoid it: at most 1 slip day a week", HabitLogic.goalText(h(frequency = "weekly", perWeek = 1, polarity = "bad")))
        assertEquals("At most 60 minutes a day", HabitLogic.goalText(h("numeric", 60.0, "minutes", polarity = "bad")))
        assertEquals("At most 2 drinks a day, at most 2 slip days a week",
            HabitLogic.goalText(h("numeric", 2.0, "drinks", "weekly", 2, "bad")))
    }

    @Test fun `stats match the web`() {
        assertEquals(listOf("Streak" to "1 day", "This week" to "3 of 7"),
            HabitLogic.stats(HabitRow(h(), null, 1, 3 to 7)))
        assertEquals(listOf("Clean" to "2 weeks", "Slips this week" to "1 of 2 allowed"),
            HabitLogic.stats(HabitRow(h(frequency = "weekly", perWeek = 2, polarity = "bad"), null, 2, 1 to 2)))
        assertEquals(listOf("Clean" to "0 days", "Slips this week" to "4"),
            HabitLogic.stats(HabitRow(h(polarity = "bad"), null, 0, 4 to 0)))
        assertEquals(listOf("Last 7 days" to "12.5 glasses"),
            HabitLogic.stats(HabitRow(h("numeric", unit = "glasses"), null, null, 0 to 0, 12.5)))
    }

    @Test fun `per week falls back when polarity changes`() {
        assertEquals(3, HabitLogic.perWeekValue(HabitForm(perWeek = 3)))
        assertEquals(1, HabitLogic.perWeekValue(HabitForm(perWeek = 7, polarity = "bad")))
        assertEquals(3, HabitLogic.perWeekValue(HabitForm(perWeek = 0)))
        assertEquals(0, HabitLogic.perWeekValue(HabitForm(perWeek = 0, polarity = "bad")))
    }

    @Test fun `form round trip and errors`() {
        val stored = h("numeric", 2.0, "drinks", "weekly", 2, "bad", "sunset")
        val input = HabitLogic.toInput(HabitLogic.formFor(stored), keptColor = "sunset").getOrThrow()
        assertEquals(2.0, input.target); assertEquals("drinks", input.unit); assertEquals(2, input.perWeek)
        assertEquals("sunset", input.color)
        assertEquals(null, HabitLogic.toInput(HabitForm(name = "Read", kind = "numeric", target = " ")).getOrThrow().target)
        assertEquals("Enter a number for the target",
            HabitLogic.toInput(HabitForm(name = "Read", kind = "numeric", target = "lots")).exceptionOrNull()!!.message)
        assertEquals("Give the habit a name", HabitLogic.toInput(HabitForm()).exceptionOrNull()!!.message)
        val daily = HabitLogic.toInput(HabitForm(name = "Walk", target = "abc", unit = "x")).getOrThrow()
        assertEquals(null, daily.target); assertEquals(null, daily.perWeek); assertEquals(null, daily.unit)
        assertTrue(HabitLogic.toInput(HabitForm(name = "Walk", frequency = "weekly", perWeek = 7)).isSuccess)
    }
}
