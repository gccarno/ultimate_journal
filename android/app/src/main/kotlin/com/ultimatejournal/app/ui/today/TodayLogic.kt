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

    /** A date opened from History: never past today. */
    fun clampDate(date: String, today: String): String = minOf(date, today)

    fun stepperNext(value: Double?, delta: Double): Double = maxOf(0.0, (value ?: 0.0) + delta)

    fun number(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

    fun habitLabel(row: HabitRow): String {
        val h = row.habit
        val unit = h.unit?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
        if (h.kind == "numeric" && h.target == null) return "${number(row.total7)}$unit in the last 7 days"
        if (h.polarity == "bad") {
            if (h.kind == "numeric") return "${number(row.value ?: 0.0)} / limit ${number(h.target!!)}$unit"
            val n = row.streak ?: 0
            return if (h.frequency == "weekly") "$n clean ${if (n == 1) "week" else "weeks"}"
            else "$n clean ${if (n == 1) "day" else "days"}"
        }
        if (h.kind == "numeric") return "${number(row.value ?: 0.0)}/${number(h.target!!)}$unit"
        return if (h.frequency == "weekly") "${row.week.first}/${row.week.second} this week" else "${row.streak ?: 0}-day streak"
    }

    /** (good, bad) habits, each in the order given. */
    fun groups(rows: List<HabitRow>): Pair<List<HabitRow>, List<HabitRow>> =
        rows.partition { it.habit.polarity != "bad" }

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
     * Decides the draft for [key] given the day state that was loaded for [dayKey] (entry stored at [entryUpdatedAt]).
     * Returns null (leave the draft alone) when the day is for another (date, slot), the draft has unsaved edits or a
     * save in flight, or the stored row is not newer than the one the draft shows (a query result from before our own
     * save can arrive after it). A clean draft follows newer stored rows (e.g. pulled by sync).
     */
    fun seed(
        current: Draft?,
        key: String,
        dayKey: String,
        entryUpdatedAt: String?,
        entryMood: Int?,
        entryFields: Map<String, String>,
        slotKey: String,
        saving: Boolean = false,
    ): Draft? {
        if (dayKey != key) return null
        if (current != null && current.key == key) {
            if (current.touched || saving) return null
            if (!isNewer(entryUpdatedAt, current.baseUpdatedAt)) return null
        }
        val stored = fieldKeys(slotKey).associateWith { entryFields[it] ?: "" }
        return Draft(key, entryMood, stored, entryUpdatedAt)
    }

    /** Timestamps share one fixed UTC format, so string order is time order; no entry is oldest. */
    private fun isNewer(a: String?, b: String?): Boolean = a != null && (b == null || a > b)

    /**
     * After [saved] was written as the stored row ([storedUpdatedAt], [storedMood], [storedFields]): the clean draft to
     * show, or null when [current] is no longer the object that was saved (keystrokes typed during the save keep their
     * touched flags for the next save). The clean draft is built from the stored row, because the save merged only the
     * touched values into it: untouched fields and mood may hold a newer remote edit the draft never showed.
     */
    fun afterSave(
        current: Draft?,
        saved: Draft,
        storedUpdatedAt: String,
        storedMood: Int?,
        storedFields: Map<String, String>,
    ): Draft? =
        if (current === saved) {
            Draft(saved.key, storedMood, saved.fields.keys.associateWith { storedFields[it] ?: "" }, storedUpdatedAt)
        } else {
            null
        }

    /** What to save: only the touched fields; mood only counts when [SavePayload.moodChanged] (the repository keeps the stored one). */
    fun savePayload(draft: Draft): SavePayload =
        SavePayload(draft.mood, draft.moodTouched, draft.fields.filterKeys { it in draft.touchedFields })
}

data class SavePayload(val mood: Int?, val moodChanged: Boolean, val fields: Map<String, String>)

data class Draft(
    val key: String,
    val mood: Int?,
    val fields: Map<String, String>,
    /** updated_at of the stored entry this draft was seeded from (null: no entry yet). */
    val baseUpdatedAt: String? = null,
    val moodTouched: Boolean = false,
    val touchedFields: Set<String> = emptySet(),
) {
    val touched get() = moodTouched || touchedFields.isNotEmpty()
    fun withMood(m: Int) = copy(mood = m, moodTouched = true)
    fun withField(k: String, v: String) = copy(fields = fields + (k to v), touchedFields = touchedFields + k)
}
