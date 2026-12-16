package com.ultimatejournal.app.ui.thought

import com.ultimatejournal.app.data.Emotion
import com.ultimatejournal.app.data.ThoughtInput
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object ThoughtLogic {
    fun canSave(input: ThoughtInput): Boolean =
        input.automaticThought.isNotBlank() && input.emotions.all {
            it.name.isNotBlank() && it.before in 0..100 && (it.after == null || it.after in 0..100)
        }

    /**
     * Parsed emotions, or null when a rating is unparseable (blank "before" is invalid; blank "after" is none).
     * A row with no name, no "after" and an untouched default "before" is an unused row and is skipped.
     */
    fun emotions(rows: List<EmotionRow>): List<Emotion>? {
        val used = rows.filter {
            it.name.isNotBlank() || it.after.isNotBlank() || (it.before.isNotBlank() && it.before != EmotionRow.DEFAULT_BEFORE)
        }
        return used.map { r ->
            val before = clampRating(r.before) ?: return null
            val after = if (r.after.isBlank()) null else (clampRating(r.after) ?: return null)
            Emotion(r.name.trim(), before, after)
        }
    }

    /** True when the form's content differs from what was loaded (or the blank new form). */
    fun isDirty(baseline: ThoughtForm, current: ThoughtForm): Boolean = baseline.content() != current.content()

    private fun ThoughtForm.content() = copy(loading = false, saved = false, saving = false, loadFailed = false)

    /** Save is off while loading or saving, and for good when an existing record failed to load. */
    fun blocked(f: ThoughtForm): Boolean = f.loading || f.saving || f.loadFailed

    /** Digits only, 0..100; blank or out of range is null. */
    fun clampRating(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty() || !t.all { it in '0'..'9' } || t.length > 3) return null
        return t.toInt().takeIf { it in 0..100 }
    }

    /** Known selected ids in order, then preserved unknown ids (written by another client) in their original order. */
    fun knownDistortions(selected: List<String>, known: Set<String>, preserved: List<String> = emptyList()): List<String> {
        val kept = selected.filter { it in known }
        return kept + preserved.filter { it !in known && it !in kept }.distinct()
    }

    /** Corrupt or foreign JSON falls back to an empty list. */
    fun decodeEmotions(json: String): List<Emotion> =
        runCatching { Json.decodeFromString<List<Emotion>>(json) }.getOrDefault(emptyList())

    fun decodeIds(json: String): List<String> =
        runCatching { Json.decodeFromString(ListSerializer(String.serializer()), json) }.getOrDefault(emptyList())
}
