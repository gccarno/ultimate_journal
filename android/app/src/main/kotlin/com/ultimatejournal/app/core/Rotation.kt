package com.ultimatejournal.app.core

import java.security.MessageDigest

/** Port of backend/app/core/rotation.py: never-used first, then least recently used, ties by sha256("date|id"). */
object Rotation {
    private fun tie(date: String, id: String): String =
        MessageDigest.getInstance("SHA-256").digest("$date|$id".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun pick(candidates: List<Prompt>, lastUsed: Map<String, String>, date: String): Prompt? =
        candidates.minWithOrNull(
            compareBy<Prompt> { lastUsed[it.id] ?: "" }.thenBy { tie(date, it.id) },
        )
}
