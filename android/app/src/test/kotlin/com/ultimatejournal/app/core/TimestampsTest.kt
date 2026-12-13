package com.ultimatejournal.app.core

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class TimestampsTest {
    @Test fun wholeSeconds() =
        assertEquals("2026-12-09T07:15:02.000Z", Timestamps.format(Instant.parse("2026-12-09T07:15:02Z")))

    @Test fun truncatesToMillis() =
        assertEquals("2026-12-09T07:15:02.123Z", Timestamps.format(Instant.parse("2026-12-09T07:15:02.123456Z")))
}
