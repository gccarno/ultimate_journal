package com.ultimatejournal.app.ui.today

import com.ultimatejournal.app.data.HabitRow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Pure helpers for the Today screen. */
object TodayLogic {
    /** Dates are `YYYY-MM-DD`, so string order is date order. */
    fun canGoForward(date: String, today: String): Boolean = date < today

    fun stepperNext(value: Double?, delta: Double): Double = maxOf(0.0, (value ?: 0.0) + delta)

    fun number(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

    fun habitLabel(row: HabitRow): String {
        val h = row.habit
        if (h.kind == "numeric") {
            val target = h.target?.let { "/${number(it)}" } ?: ""
            val unit = h.unit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
            return "${number(row.value ?: 0.0)}$target$unit"
        }
        return if (h.frequency == "weekly") "${row.week.first}/${row.week.second} this week" else "streak ${row.streak}"
    }

    /** The entry's `fields` JSON object as a string map (non-string values are ignored). */
    fun parseFields(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        val obj = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return emptyMap()
        return obj.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
    }

    fun fieldKeys(slotKey: String): List<String> =
        if (slotKey == "morning") listOf("intention", "answer") else listOf("went_well", "answer")

    /** Where `date` goes when the local day may have changed: only a screen sitting on the old "today" follows. */
    fun rollover(date: String, oldToday: String, newToday: String): String =
        if (date == oldToday) newToday else date

    /**
     * Decides the draft for [key] given the day state that was loaded for [dayKey].
     * Returns null (leave the draft alone) when the day is for another (date, slot), or the user has already edited.
     */
    fun seed(current: Draft?, key: String, dayKey: String, entryMood: Int?, entryFields: Map<String, String>, slotKey: String): Draft? {
        if (dayKey != key) return null
        if (current != null && current.key == key && current.touched) return null
        val stored = fieldKeys(slotKey).associateWith { entryFields[it] ?: "" }
        return Draft(key, entryMood, stored)
    }

    /** Mood and fields to save: only what the user touched; stored mood is kept unless mood was changed. */
    fun savePayload(draft: Draft, storedMood: Int?): Pair<Int?, Map<String, String>> =
        (if (draft.moodTouched) draft.mood else storedMood) to draft.fields.filterKeys { it in draft.touchedFields }
}

data class Draft(
    val key: String,
    val mood: Int?,
    val fields: Map<String, String>,
    val moodTouched: Boolean = false,
    val touchedFields: Set<String> = emptySet(),
) {
    val touched get() = moodTouched || touchedFields.isNotEmpty()
    fun withMood(m: Int) = copy(mood = m, moodTouched = true)
    fun withField(k: String, v: String) = copy(fields = fields + (k to v), touchedFields = touchedFields + k)
}
