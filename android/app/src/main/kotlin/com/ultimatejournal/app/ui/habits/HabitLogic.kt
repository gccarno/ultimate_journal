package com.ultimatejournal.app.ui.habits

import com.ultimatejournal.app.data.HabitEntity
import com.ultimatejournal.app.data.HabitInput
import com.ultimatejournal.app.data.HabitRow
import com.ultimatejournal.app.data.WriteRules
import com.ultimatejournal.app.ui.today.TodayLogic

/** What the habit editor holds; text fields stay as typed until saved. */
data class HabitForm(
    val name: String = "",
    val kind: String = "boolean",
    val target: String = "",
    val unit: String = "",
    val frequency: String = "daily",
    val perWeek: Int = 3,
    val polarity: String = "good",
    val color: String? = null,
) {
    val bad get() = polarity == "bad"
}

/** Pure helpers for the Habits screens (ports of the web `goalText` and `HabitForm`). */
object HabitLogic {
    private fun amount(h: HabitEntity) = "${TodayLogic.number(h.target!!)} ${h.unit.orEmpty()}".trim()

    /** One line describing what the habit asks for. */
    fun goalText(h: HabitEntity): String {
        if (h.kind == "numeric" && h.target == null) return h.unit?.takeIf { it.isNotBlank() }?.let { "Tracking $it" } ?: "Tracking only"
        if (h.polarity == "bad") {
            val limit = if (h.kind == "numeric") "At most ${amount(h)} a day" else "Avoid it"
            if (h.frequency != "weekly") return if (h.kind == "numeric") limit else "Avoid it every day"
            val n = h.perWeek ?: 0
            val slips = if (n == 0) "no slip days" else "at most $n slip ${if (n == 1) "day" else "days"} a week"
            return if (h.kind == "numeric") "$limit, $slips" else "Avoid it: $slips"
        }
        if (h.frequency == "weekly") {
            val times = "${h.perWeek} ${if (h.perWeek == 1) "time" else "times"} a week"
            return if (h.kind == "numeric") "${amount(h)}, $times" else times
        }
        return if (h.kind == "numeric") "${amount(h)} a day" else "Every day"
    }

    /** (label, value) pairs for the stats on a habit card, as on the web Habits page. */
    fun stats(row: HabitRow): List<Pair<String, String>> {
        val h = row.habit
        if (h.kind == "numeric" && h.target == null) {
            return listOf("Last 7 days" to "${TodayLogic.number(row.total7)}${h.unit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""}")
        }
        val n = row.streak ?: 0
        val unit = if (h.frequency == "weekly") (if (n == 1) "week" else "weeks") else (if (n == 1) "day" else "days")
        val (done, goal) = row.week
        return if (h.polarity == "bad") {
            listOf("Clean" to "$n $unit", "Slips this week" to if (h.frequency == "weekly") "$done of $goal allowed" else "$done")
        } else {
            listOf("Streak" to "$n $unit", "This week" to "$done of $goal")
        }
    }

    /** Good: times per week 1-7. Bad: most slip days allowed, 0-6. */
    fun perWeekOptions(bad: Boolean): List<Int> = if (bad) (0..6).toList() else (1..7).toList()

    /** The per-week value to show, falling back when a polarity switch left it out of range. */
    fun perWeekValue(form: HabitForm): Int =
        form.perWeek.takeIf { it in perWeekOptions(form.bad) } ?: if (form.bad) 1 else 3

    fun formFor(h: HabitEntity): HabitForm = HabitForm(
        name = h.name, kind = h.kind, target = h.target?.let(TodayLogic::number).orEmpty(), unit = h.unit.orEmpty(),
        frequency = h.frequency, perWeek = h.perWeek ?: 3, polarity = h.polarity, color = h.color,
    )

    /** The input to save, or an error to show. An empty target means tracking only. */
    fun toInput(form: HabitForm, keptColor: String? = null): Result<HabitInput> {
        val targetText = form.target.trim()
        val target = if (form.kind == "numeric" && targetText.isNotEmpty()) {
            targetText.toDoubleOrNull()?.takeIf { it.isFinite() }
                ?: return Result.failure(IllegalArgumentException("Enter a number for the ${if (form.bad) "limit" else "target"}"))
        } else {
            null
        }
        val input = HabitInput(
            name = form.name, kind = form.kind, unit = form.unit.takeIf { form.kind == "numeric" }, target = target,
            frequency = form.frequency, perWeek = if (form.frequency == "weekly") perWeekValue(form) else null,
            polarity = form.polarity, color = form.color,
        )
        return WriteRules.habitError(input, keptColor)?.let { Result.failure(IllegalArgumentException(it)) } ?: Result.success(input)
    }
}
