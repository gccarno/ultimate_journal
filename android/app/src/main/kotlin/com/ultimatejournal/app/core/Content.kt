package com.ultimatejournal.app.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Prompt(val id: String, val text: String, val slot: String, val technique: String, val builtin: Boolean = true)

@Serializable
data class Distortion(val id: String, val name: String, val description: String, val example: String)

/** One cell of a row. [kind] is `text`, or `rating`: a whole number from 0 to 100. */
@Serializable
data class WorksheetColumn(val id: String, val kind: String, val label: String)

/** Columns filled in after the fact, asked as a step of their own. */
@Serializable
data class WorksheetLater(val label: String, val hint: String = "", val columns: List<WorksheetColumn>)

/**
 * One question. [kind] is one of:
 * - `text`
 * - `split`: 100 points shared by [left] and [right], answered as the left side's points
 * - `rows`: a list you add to, answered as objects keyed by column id; the first column names the row
 */
@Serializable
data class WorksheetField(
    val id: String,
    val kind: String,
    val label: String,
    val hint: String = "",
    val left: String = "",
    val right: String = "",
    val add: String = "",
    val columns: List<WorksheetColumn> = emptyList(),
    val later: WorksheetLater? = null,
)

/** A worksheet from `content/worksheets.json`. [titleField] is the text field that names a saved one. */
@Serializable
data class WorksheetTemplate(
    val id: String,
    val name: String,
    @SerialName("when") val whenToUse: String,
    @SerialName("title_field") val titleField: String,
    /** Built-in prompts that offer this worksheet. */
    val prompts: List<String> = emptyList(),
    val fields: List<WorksheetField>,
)

/** A quote from `content/quotes.json`, or one of the user's own. An own quote has no [source] and its [slot] may be `both`. */
@Serializable
data class Quote(val id: String, val slot: String, val text: String, val author: String, val source: String = "") {
    /** "Seneca, Letters 12"; empty when nothing is known. */
    val credit: String get() = listOf(author, source).filter { it.isNotEmpty() }.joinToString()
}

object ContentParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun prompts(json: String): List<Prompt> = this.json.decodeFromString(json)

    fun distortions(json: String): List<Distortion> = this.json.decodeFromString(json)

    fun worksheets(json: String): List<WorksheetTemplate> = this.json.decodeFromString(json)

    fun quotes(json: String): List<Quote> = this.json.decodeFromString(json)
}
