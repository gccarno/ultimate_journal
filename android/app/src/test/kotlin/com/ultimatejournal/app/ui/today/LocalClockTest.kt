package com.ultimatejournal.app.ui.today

import com.ultimatejournal.app.core.Slot
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalClockTest {
    // I3: the zone is read on every call, so travelling (or a zone change) moves "today" and the default slot.
    @Test fun followsZoneChangesAfterCreation() {
        var zone: ZoneId = ZoneOffset.UTC
        val local = LocalClock(Clock.fixed(Instant.parse("2026-12-12T23:30:00Z"), ZoneOffset.UTC)) { zone }
        assertEquals("2026-12-12", local.today())
        assertEquals(Slot.EVENING, local.defaultSlot())
        zone = ZoneId.of("Asia/Tokyo")
        assertEquals("2026-12-13", local.today())
        assertEquals(Slot.MORNING, local.defaultSlot())
    }
}
