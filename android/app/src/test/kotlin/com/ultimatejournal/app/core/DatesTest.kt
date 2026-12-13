package com.ultimatejournal.app.core

import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DatesTest {
    @Test fun todayUsesClockZone() {
        val c = Clock.fixed(Instant.parse("2026-12-12T04:30:00Z"), ZoneId.of("America/New_York"))
        assertEquals("2026-12-11", Dates.today(c))
    }

    @Test fun shiftCrossesMonth() = assertEquals("2026-02-28", Dates.shift("2026-03-01", -1))

    @Test fun defaultSlotBoundary() {
        assertEquals(Slot.MORNING, Dates.defaultSlot(LocalTime.of(14, 59)))
        assertEquals(Slot.EVENING, Dates.defaultSlot(LocalTime.of(15, 0)))
    }
}
