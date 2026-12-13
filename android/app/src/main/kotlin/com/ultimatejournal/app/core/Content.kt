package com.ultimatejournal.app.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Prompt(val id: String, val text: String, val slot: String, val technique: String, val builtin: Boolean = true)

@Serializable
data class Distortion(val id: String, val name: String, val description: String, val example: String)

object ContentParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun prompts(json: String): List<Prompt> = this.json.decodeFromString(json)

    fun distortions(json: String): List<Distortion> = this.json.decodeFromString(json)
}
