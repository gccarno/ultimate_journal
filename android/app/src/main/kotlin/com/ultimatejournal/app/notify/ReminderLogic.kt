package com.ultimatejournal.app.notify

import java.time.LocalTime
import java.time.ZonedDateTime

object ReminderLogic {
    /** Today at [time] if still ahead of [now], else tomorrow at [time] (in now's zone). */
    fun nextTrigger(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val today = now.with(time)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }

    /** Skip the reminder when the slot's entry already exists. */
    fun shouldNotify(entryExists: Boolean): Boolean = !entryExists

    /** Android 13+ needs a runtime grant before notifications show; ask when reminders are on without it. */
    fun shouldRequestNotificationPermission(enabled: Boolean, granted: Boolean, sdk: Int): Boolean =
        enabled && !granted && sdk >= 33
}
