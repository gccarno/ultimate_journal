package com.ultimatejournal.app.ui.thought

import com.ultimatejournal.app.data.ThoughtInput

object ThoughtLogic {
    fun canSave(input: ThoughtInput): Boolean =
        input.automaticThought.isNotBlank() && input.emotions.all {
            it.name.isNotBlank() && it.before in 0..100 && (it.after == null || it.after in 0..100)
        }

    /** Digits only, 0..100; blank or out of range is null. */
    fun clampRating(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty() || !t.all { it in '0'..'9' } || t.length > 3) return null
        return t.toInt().takeIf { it in 0..100 }
    }

    fun knownDistortions(selected: List<String>, known: Set<String>): List<String> =
        selected.filter { it in known }
}
