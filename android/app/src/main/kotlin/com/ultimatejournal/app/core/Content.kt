package com.ultimatejournal.app.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Prompt(val id: String, val text: String, val slot: String, val technique: String, val builtin: Boolean = true)

@Serializable
data class Distortion(val id: String, val name: String, val description: String, val example: String)

/** One question. [kind] is `text`, or `split`: 100 points shared by [left] and [right], answered as the left side's points. */
@Serializable
data class WorksheetField(
    val id: String,
    val kind: String,
    val label: String,
    val hint: String = "",
    val left: String = "",
    val right: String = "",
)

/** A worksheet from `content/worksheets.json`. [titleField] is the text field that names a saved one. */
@Serializable
data class WorksheetTemplate(
    val id: String,
    val name: String,
    @SerialName("when") val whenToUse: String,
    @SerialName("title_field") val titleField: String,
    val fields: List<WorksheetField>,
)

object ContentParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun prompts(json: String): List<Prompt> = this.json.decodeFromString(json)

    fun distortions(json: String): List<Distortion> = this.json.decodeFromString(json)

    fun worksheets(json: String): List<WorksheetTemplate> = this.json.decodeFromString(json)
}
