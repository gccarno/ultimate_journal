package com.ultimatejournal.app.data

import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Slot
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class Emotion(val name: String, val before: Int, val after: Int? = null)

data class ThoughtInput(
    val date: String,
    val entryId: String?,
    val situation: String,
    val automaticThought: String,
    val emotions: List<Emotion>,
    val distortions: List<String>,
    val evidenceFor: String,
    val evidenceAgainst: String,
    val balancedThought: String,
)

/** Pure local-write rules (mirrors backend/app/api/{entries,habits,thoughts}.py and core/store.upsert). */
object WriteRules {
    const val DEVICE = "android"
    private val json = Json
    private val fieldsSerializer = MapSerializer(String.serializer(), String.serializer())

    fun entry(
        existing: EntryEntity?,
        date: String,
        slot: Slot,
        mood: Int?,
        fields: Map<String, String>,
        suggested: Prompt?,
        now: String,
        moodChanged: Boolean = true,
    ): EntryEntity {
        val live = existing?.takeIf { !it.deleted }
        val merged = (live?.let { json.decodeFromString(fieldsSerializer, it.fields) } ?: emptyMap()) + fields
        return EntryEntity(
            id = "${date}_${slot.key}",
            createdAt = existing?.createdAt ?: now, // store.upsert never rewrites created_at, even when reviving
            updatedAt = now, deleted = false, dirty = true, device = DEVICE,
            date = date, slot = slot.key, mood = if (moodChanged) mood else live?.mood,
            promptId = if (live != null) live.promptId else suggested?.id,
            promptText = if (live != null) live.promptText else suggested?.text,
            fields = json.encodeToString(fieldsSerializer, merged),
        )
    }

    fun checkin(habit: HabitEntity, date: String, value: Double, now: String): Pair<CheckinEntity, HabitEntity?> {
        val checkin = CheckinEntity(
            id = "${habit.id}_$date", createdAt = now, updatedAt = now, deleted = false, dirty = true,
            device = DEVICE, habitId = habit.id, date = date, value = value,
        )
        val moved = if (date < habit.startDate) {
            habit.copy(startDate = date, updatedAt = now, deleted = false, dirty = true, device = DEVICE)
        } else {
            null
        }
        return checkin to moved
    }

    fun thoughtRecord(
        existing: ThoughtRecordEntity?,
        input: ThoughtInput,
        now: String,
        newId: () -> String,
    ): ThoughtRecordEntity = ThoughtRecordEntity(
        id = existing?.id ?: newId(),
        createdAt = existing?.createdAt ?: now,
        updatedAt = now, deleted = false, dirty = true, device = DEVICE,
        entryId = input.entryId, date = input.date, situation = input.situation,
        automaticThought = input.automaticThought,
        emotions = json.encodeToString(input.emotions),
        distortions = json.encodeToString(input.distortions),
        evidenceFor = input.evidenceFor, evidenceAgainst = input.evidenceAgainst,
        balancedThought = input.balancedThought,
    )
}
