package com.ultimatejournal.app.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class HabitSpec(
    val kind: String,
    val target: Double?,
    val frequency: String,
    val perWeek: Int?,
    val startDate: String,
)

/** Exact port of backend/app/core/habits.py (ISO weeks, Monday start). */
object Habits {
    fun isMet(spec: HabitSpec, value: Double?): Boolean {
        if (value == null) return false
        if (spec.kind == "boolean") return value >= 1
        return spec.target != null && value >= spec.target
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

    fun currentStreak(spec: HabitSpec, values: Map<String, Double>, today: String): Int {
        val t = LocalDate.parse(today)
        val start = LocalDate.parse(spec.startDate)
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

    fun weekProgress(spec: HabitSpec, values: Map<String, Double>, today: String): Pair<Int, Int> {
        val t = LocalDate.parse(today)
        val goal = if (spec.frequency == "weekly" && spec.perWeek != null && spec.perWeek != 0) spec.perWeek else 7
        return Pair(metInWeek(spec, values, monday(t), t), goal)
    }
}
