package com.ultimatejournal.app.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** One day of the Habits page grid. */
data class GridCell(val date: String, val value: Double?, val met: Boolean, val beforeStart: Boolean)

data class HabitSpec(
    val kind: String,
    val target: Double?,
    val frequency: String,
    val perWeek: Int?,
    val startDate: String,
    /** "good" (build it) or "bad" (break it: a tick is a slip, a numeric target is a limit). */
    val polarity: String = "good",
)

/** Exact port of backend/app/core/habits.py (ISO weeks, Monday start). */
object Habits {
    /** Color names a habit may have (backend `app.core.habits.SWATCHES`, in the same order). */
    val SWATCHES = listOf("green", "red", "amber", "blue", "teal", "purple", "pink", "slate")

    /** False only for a numeric habit with no target (tracking only). */
    fun hasGoal(spec: HabitSpec): Boolean = spec.kind == "boolean" || spec.target != null

    /** Whether the day counts toward the goal (for a bad habit: a clean day). */
    fun isMet(spec: HabitSpec, value: Double?): Boolean {
        if (!hasGoal(spec)) return false
        if (spec.polarity == "bad") {
            if (spec.kind == "boolean") return value == null || value < 1
            return (value ?: 0.0) <= spec.target!!
        }
        if (value == null) return false
        if (spec.kind == "boolean") return value >= 1
        return value >= spec.target!!
    }

    private fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private fun metInWeek(spec: HabitSpec, values: Map<String, Double>, monday: LocalDate, upto: LocalDate): Int {
        var n = 0
        for (i in 0L until 7L) {
            val d = monday.plusDays(i)
            if (d.isAfter(upto)) break
            if (isMet(spec, values[d.toString()])) n++
        }
        return n
    }

    private fun slipsInWeek(spec: HabitSpec, values: Map<String, Double>, monday: LocalDate, upto: LocalDate): Int {
        val start = LocalDate.parse(spec.startDate)
        var n = 0
        for (i in 0L until 7L) {
            val d = monday.plusDays(i)
            if (d.isAfter(upto)) break
            if (!d.isBefore(start) && !isMet(spec, values[d.toString()])) n++
        }
        return n
    }

    private fun badStreak(spec: HabitSpec, values: Map<String, Double>, t: LocalDate, start: LocalDate): Int {
        var streak = 0
        if (spec.frequency == "daily") {
            if (!isMet(spec, values[t.toString()])) return 0
            var d = t.minusDays(1)
            while (!d.isBefore(start) && isMet(spec, values[d.toString()])) {
                streak++
                d = d.minusDays(1)
            }
            return streak
        }
        val allowed = spec.perWeek ?: 0
        var week = monday(t)
        if (slipsInWeek(spec, values, week, t) > allowed) return 0
        week = week.minusDays(7)
        while (!week.plusDays(6).isBefore(start) && slipsInWeek(spec, values, week, week.plusDays(6)) <= allowed) {
            streak++
            week = week.minusDays(7)
        }
        return streak
    }

    /** Null for a tracking-only habit. */
    fun currentStreak(spec: HabitSpec, values: Map<String, Double>, today: String): Int? {
        if (!hasGoal(spec)) return null
        val t = LocalDate.parse(today)
        val start = LocalDate.parse(spec.startDate)
        if (spec.polarity == "bad") return badStreak(spec, values, t, start)
        var streak = 0
        if (spec.frequency == "daily") {
            var d = if (isMet(spec, values[today])) t else t.minusDays(1)
            while (!d.isBefore(start) && isMet(spec, values[d.toString()])) {
                streak++
                d = d.minusDays(1)
            }
            return streak
        }
        val goal = spec.perWeek?.takeIf { it != 0 } ?: 7
        var week = monday(t)
        if (metInWeek(spec, values, week, t) < goal) week = week.minusDays(7)
        while (!week.plusDays(6).isBefore(start) && metInWeek(spec, values, week, week.plusDays(6)) >= goal) {
            streak++
            week = week.minusDays(7)
        }
        return streak
    }

    /** Good: (days met this week, goal). Bad: (slip days this week, slips allowed). Tracking only: (0, 0). */
    fun weekProgress(spec: HabitSpec, values: Map<String, Double>, today: String): Pair<Int, Int> {
        val t = LocalDate.parse(today)
        if (!hasGoal(spec)) return Pair(0, 0)
        if (spec.polarity == "bad") {
            val allowed = if (spec.frequency == "weekly") spec.perWeek ?: 0 else 0
            return Pair(slipsInWeek(spec, values, monday(t), t), allowed)
        }
        val goal = if (spec.frequency == "weekly" && spec.perWeek != null && spec.perWeek != 0) spec.perWeek else 7
        return Pair(metInWeek(spec, values, monday(t), t), goal)
    }

    /** Sum of the values for the [days] dates ending at [today]. */
    fun recentTotal(values: Map<String, Double>, today: String, days: Int = 7): Double {
        val t = LocalDate.parse(today)
        return (0 until days).sumOf { values[t.minusDays(it.toLong()).toString()] ?: 0.0 }
    }

    /** One cell per day from [start] to [end] inclusive (port of `completion_grid`). */
    fun completionGrid(spec: HabitSpec, values: Map<String, Double>, start: String, end: String): List<GridCell> {
        val out = mutableListOf<GridCell>()
        var d = LocalDate.parse(start)
        val e = LocalDate.parse(end)
        val s = LocalDate.parse(spec.startDate)
        while (!d.isAfter(e)) {
            val v = values[d.toString()]
            out += GridCell(d.toString(), v, isMet(spec, v), d.isBefore(s))
            d = d.plusDays(1)
        }
        return out
    }
}
