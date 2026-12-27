package com.ultimatejournal.app.data

import com.ultimatejournal.app.core.Habits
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

/** What the habit editor sends. [kind] only counts for a new habit: it never changes later. */
data class HabitInput(
    val name: String,
    val kind: String,
    val unit: String?,
    val target: Double?,
    val frequency: String,
    val perWeek: Int?,
    val polarity: String,
    /** A swatch name, or null for the polarity default. */
    val color: String?,
)

/** What the quote form sends. [slot] is "morning", "evening" or "both". */
data class QuoteInput(val text: String = "", val author: String = "", val slot: String = "both")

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

    /** [answers] is the whole JSON object, including any answers this version doesn't know. */
    fun worksheet(
        existing: WorksheetEntity?,
        id: String,
        templateId: String,
        date: String,
        answers: String,
        now: String,
        entryId: String? = null,
    ) = WorksheetEntity(
        id = id, createdAt = existing?.createdAt ?: now, updatedAt = now, deleted = false, dirty = true,
        device = DEVICE, entryId = if (existing != null) existing.entryId else entryId, date = date,
        templateId = templateId, answers = answers,
    )

    fun deleteWorksheet(existing: WorksheetEntity, now: String): WorksheetEntity =
        existing.copy(deleted = true, updatedAt = now, dirty = true, device = DEVICE)

    /** The first problem with [input] (the checks in backend `HabitIn`), or null. [keptColor] is a stored color to allow. */
    fun habitError(input: HabitInput, keptColor: String? = null): String? {
        val bad = input.polarity == "bad"
        if (input.name.isBlank()) return "Give the habit a name"
        val target = input.target.takeIf { input.kind == "numeric" }
        if (target != null && target < 0) return if (bad) "A limit can't be negative" else "A target must be more than 0"
        if (target != null && !bad && target <= 0) return "A target must be more than 0"
        if (input.frequency == "weekly") {
            val n = input.perWeek ?: return "Pick how many days a week"
            if (bad && n !in 0..6) return "Slip days per week must be 0-6"
            if (!bad && n !in 1..7) return "Times per week must be 1-7"
        }
        if (input.color != null && input.color !in Habits.SWATCHES && input.color != keptColor) return "Unknown color"
        return null
    }

    private fun HabitEntity.applying(input: HabitInput, now: String): HabitEntity {
        val numeric = kind == "numeric"
        return copy(
            updatedAt = now, deleted = false, dirty = true, device = DEVICE,
            name = input.name.trim(),
            unit = if (numeric) input.unit?.trim()?.takeIf { it.isNotEmpty() } else null,
            target = if (numeric) input.target else null,
            frequency = input.frequency,
            perWeek = if (input.frequency == "weekly") input.perWeek else null,
            polarity = input.polarity,
            color = input.color,
        )
    }

    fun newHabit(input: HabitInput, today: String, now: String, newId: () -> String): HabitEntity {
        habitError(input)?.let { throw IllegalArgumentException(it) }
        val blank = HabitEntity(
            id = newId(), createdAt = now, updatedAt = now, deleted = false, dirty = true, device = DEVICE,
            name = "", kind = input.kind, unit = null, target = null, frequency = "daily", perWeek = null,
            startDate = today, archived = false, sort = 0,
        )
        return blank.applying(input, now)
    }

    /** Kind, start date, sort, archived and created_at are kept. A color from a newer version may stay as it is. */
    fun editHabit(existing: HabitEntity, input: HabitInput, now: String): HabitEntity {
        habitError(input.copy(kind = existing.kind), keptColor = existing.color)?.let { throw IllegalArgumentException(it) }
        return existing.applying(input, now)
    }

    fun archiveHabit(existing: HabitEntity, archived: Boolean, now: String): HabitEntity =
        existing.copy(archived = archived, updatedAt = now, dirty = true, device = DEVICE)

    /** Soft delete; the habit's check-ins stay, as on the web. */
    fun deleteHabit(existing: HabitEntity, now: String): HabitEntity =
        existing.copy(deleted = true, updatedAt = now, dirty = true, device = DEVICE)

    /** A custom prompt (backend `PromptIn`): it joins the rotation for [slot] at once. */
    fun newPrompt(text: String, slot: String, technique: String, now: String, newId: () -> String): PromptEntity {
        require(text.isNotBlank()) { "Write the prompt first" }
        return PromptEntity(
            id = newId(), createdAt = now, updatedAt = now, deleted = false, dirty = true, device = DEVICE,
            text = text.trim(), slot = slot, technique = technique, active = true,
        )
    }

    /** Backend `PromptPatch`: null leaves a value as it is. Entries keep the prompt text pinned when they were saved. */
    fun editPrompt(existing: PromptEntity, text: String?, active: Boolean?, now: String): PromptEntity {
        require(text == null || text.isNotBlank()) { "Write the prompt first" }
        return existing.copy(
            text = text?.trim() ?: existing.text, active = active ?: existing.active,
            updatedAt = now, deleted = false, dirty = true, device = DEVICE,
        )
    }

    fun deletePrompt(existing: PromptEntity, now: String): PromptEntity =
        existing.copy(deleted = true, updatedAt = now, dirty = true, device = DEVICE)

    /** One of the user's own quotes (backend `QuoteIn`). [today] is the local date it counts from. */
    fun newQuote(input: QuoteInput, today: String, now: String, newId: () -> String): QuoteEntity {
        require(input.text.isNotBlank()) { "Write the quote first" }
        return QuoteEntity(
            id = newId(), createdAt = now, updatedAt = now, deleted = false, dirty = true, device = DEVICE,
            text = input.text.trim(), author = input.author.trim(), slot = input.slot, active = true, startDate = today,
        )
    }

    /** Backend `QuotePatch`: null leaves a value as it is. The start date never changes. */
    fun editQuote(existing: QuoteEntity, input: QuoteInput?, active: Boolean?, now: String): QuoteEntity {
        require(input == null || input.text.isNotBlank()) { "Write the quote first" }
        return existing.copy(
            text = input?.text?.trim() ?: existing.text, author = input?.author?.trim() ?: existing.author,
            slot = input?.slot ?: existing.slot, active = active ?: existing.active,
            updatedAt = now, deleted = false, dirty = true, device = DEVICE,
        )
    }

    fun deleteQuote(existing: QuoteEntity, now: String): QuoteEntity =
        existing.copy(deleted = true, updatedAt = now, dirty = true, device = DEVICE)
}
