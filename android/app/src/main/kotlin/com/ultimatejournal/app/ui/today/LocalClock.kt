package com.ultimatejournal.app.ui.today

import com.ultimatejournal.app.core.Dates
import com.ultimatejournal.app.core.Slot
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Local date and default slot from the (UTC) app clock; the zone is read on every call, so zone changes are followed. */
class LocalClock(private val clock: Clock, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private fun local() = clock.withZone(zone())

    fun today(): String = LocalDate.now(local()).toString()

    fun defaultSlot(): Slot = Dates.defaultSlot(LocalTime.now(local()))
}
