package com.ultimatejournal.app.core

import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime

enum class Slot(val key: String) { MORNING("morning"), EVENING("evening") }

/** Dates are local `YYYY-MM-DD` strings. */
object Dates {
    fun today(clock: Clock = Clock.systemDefaultZone()): String = LocalDate.now(clock).toString()

    fun shift(date: String, days: Long): String = LocalDate.parse(date).plusDays(days).toString()

    fun defaultSlot(time: LocalTime): Slot = if (time.hour < 15) Slot.MORNING else Slot.EVENING
}
