package com.ultimatejournal.app.ui.history

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** What the calendar needs from one entry. */
data class EntryMark(val date: String, val slot: String, val mood: Int?)

data class CalDay(
    val date: String,
    val day: Int,
    val morning: Boolean,
    val evening: Boolean,
    val thought: Boolean,
    val worksheet: Boolean,
    /** The evening mood, else the morning one (like the web). */
    val mood: Int?,
    val isToday: Boolean,
    val future: Boolean,
)

/** The month calendar, ported from `frontend/src/pages/History.tsx`. Months are `YYYY-MM`. */
object HistoryLogic {
    val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun bounds(month: String): Pair<String, String> {
        val ym = YearMonth.parse(month)
        return ym.atDay(1).toString() to ym.atEndOfMonth().toString()
    }

    fun shift(month: String, n: Long): String = YearMonth.parse(month).plusMonths(n).toString()

    /** Empty cells before the 1st in a Monday-first week. */
    fun lead(month: String): Int = YearMonth.parse(month).atDay(1).dayOfWeek.value - 1

    fun title(month: String, locale: Locale = Locale.getDefault()): String {
        val ym = YearMonth.parse(month)
        return "${ym.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)} ${ym.year}"
    }

    fun days(
        month: String,
        today: String,
        entries: List<EntryMark>,
        thoughtDates: Set<String>,
        worksheetDates: Set<String> = emptySet(),
    ): List<CalDay> {
        val ym = YearMonth.parse(month)
        val byDate = entries.groupBy { it.date }
        return (1..ym.lengthOfMonth()).map { n ->
            val date = ym.atDay(n).toString()
            val es = byDate[date].orEmpty()
            val m = es.firstOrNull { it.slot == "morning" }
            val ev = es.firstOrNull { it.slot == "evening" }
            CalDay(
                date = date,
                day = n,
                morning = m != null,
                evening = ev != null,
                thought = date in thoughtDates,
                worksheet = date in worksheetDates,
                mood = ev?.mood ?: m?.mood,
                isToday = date == today,
                future = date > today,
            )
        }
    }

    /** The screen-reader label, matching the web's aria-label. */
    fun label(d: CalDay): String {
        val parts = listOfNotNull(
            "morning".takeIf { d.morning }, "evening".takeIf { d.evening },
            "thought record".takeIf { d.thought }, "worksheet".takeIf { d.worksheet },
        )
        return buildString {
            append(d.date)
            if (parts.isNotEmpty()) append(": ").append(parts.joinToString(", "))
            d.mood?.let { append(", mood ").append(it) }
        }
    }

    fun currentMonth(today: String): String = LocalDate.parse(today).toString().substring(0, 7)
}
