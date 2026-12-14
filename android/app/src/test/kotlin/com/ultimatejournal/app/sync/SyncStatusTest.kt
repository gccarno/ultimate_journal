package com.ultimatejournal.app.sync

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncStatusTest {
    private val now = Instant.parse("2026-12-12T12:00:00Z")

    @Test fun never() = assertEquals("Never synced", SyncStatus.describe(null, now))

    @Test fun justNow() =
        assertEquals("Synced just now", SyncStatus.describe("2026-12-12T11:59:30.000Z", now))

    @Test fun minutes() =
        assertEquals("Synced 5 min ago", SyncStatus.describe("2026-12-12T11:55:00.000Z", now))

    @Test fun hours() =
        assertEquals("Synced 3 h ago", SyncStatus.describe("2026-12-12T09:00:00.000Z", now))

    @Test fun days() =
        assertEquals("Synced on 2026-12-10", SyncStatus.describe("2026-12-10T12:00:00.000Z", now))

    @Test fun lineWhileRunning() =
        assertEquals("Syncing...", SyncStatus.line("2026-12-12T11:59:30.000Z", null, now, running = true).text)

    @Test fun lineShowsFreshTimeAndError() {
        val l = SyncStatus.line("2026-12-12T11:55:00.000Z", "boom", now, running = false)
        assertEquals("Synced 5 min ago", l.text)
        assertEquals("boom", l.error)
    }
}
