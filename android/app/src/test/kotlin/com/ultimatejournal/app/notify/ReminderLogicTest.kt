package com.ultimatejournal.app.notify

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderLogicTest {
    private val ny = ZoneId.of("America/New_York")
    private val time = LocalTime.of(7, 30)

    @Test fun laterTodayStaysToday() {
        val now = ZonedDateTime.of(2026, 5, 1, 6, 0, 0, 0, ny)
        assertEquals(ZonedDateTime.of(2026, 5, 1, 7, 30, 0, 0, ny), ReminderLogic.nextTrigger(now, time))
    }

    @Test fun passedTimeMovesToTomorrow() {
        val now = ZonedDateTime.of(2026, 5, 1, 8, 0, 0, 0, ny)
        assertEquals(ZonedDateTime.of(2026, 5, 2, 7, 30, 0, 0, ny), ReminderLogic.nextTrigger(now, time))
    }

    @Test fun acrossDstChange() {
        val now = ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, ny)
        val next = ReminderLogic.nextTrigger(now, time)
        assertEquals("2026-03-08T07:30-04:00", next.toOffsetDateTime().toString())
    }

    @Test fun shouldNotifyOnlyWithoutEntry() {
        assertFalse(ReminderLogic.shouldNotify(true))
        assertTrue(ReminderLogic.shouldNotify(false))
    }

    @Test fun requestsPermissionOnlyWhenEnabledMissingAndApi33() {
        assertTrue(ReminderLogic.shouldRequestNotificationPermission(enabled = true, granted = false, sdk = 33))
        assertFalse(ReminderLogic.shouldRequestNotificationPermission(enabled = false, granted = false, sdk = 33))
        assertFalse(ReminderLogic.shouldRequestNotificationPermission(enabled = true, granted = true, sdk = 34))
        assertFalse(ReminderLogic.shouldRequestNotificationPermission(enabled = true, granted = false, sdk = 32))
    }
}
