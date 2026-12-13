package com.ultimatejournal.app.core

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Sync timestamps: `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` in UTC (never Instant.toString()). */
object Timestamps {
    private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun format(instant: Instant): String = FORMAT.format(instant)

    fun now(clock: Clock = Clock.systemUTC()): String = format(clock.instant())
}
