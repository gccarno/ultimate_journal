package com.ultimatejournal.app.ui.worksheets

import com.ultimatejournal.app.core.WorksheetField
import com.ultimatejournal.app.core.WorksheetTemplate
import com.ultimatejournal.app.data.WorksheetEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** A saved worksheet as a list shows it. [subject] is blank when the worksheet is unknown here or has none. */
data class WorksheetRow(
    val id: String,
    val date: String,
    val name: String,
    val subject: String,
    /** Rows still waiting for their later ratings. */
    val left: Int = 0,
) {
    val title: String get() = subject.ifEmpty { name }
    val detail: String
        get() = listOfNotNull(name.takeIf { subject.isNotEmpty() }, date, "$left left to rate".takeIf { left > 0 }).joinToString(", ")
}

/** One numbered step on screen. A list with ratings to fill in later takes two: the second has [later] set. */
data class WorksheetStep(val field: WorksheetField, val label: String, val hint: String, val later: Boolean = false)

/** Answers stay one JSON object keyed by field id, so edits keep answers that only a newer version knows. */
object WorksheetLogic {
    const val UNKNOWN = "Unknown worksheet"

    /** Null when the stored answers aren't a JSON object. */
    fun decode(json: String): JsonObject? = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()

    fun text(answers: JsonObject, id: String): String =
        (answers[id] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    /** The left side's points, or null when not answered. */
    fun points(answers: JsonObject, id: String): Int? =
        (answers[id] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 0..100 }

    fun answer(answers: JsonObject, id: String, value: String) = JsonObject(answers + (id to JsonPrimitive(value)))

    fun answer(answers: JsonObject, id: String, value: Int) = JsonObject(answers + (id to JsonPrimitive(value)))

    fun canSave(template: WorksheetTemplate, answers: JsonObject): Boolean = text(answers, template.titleField).isNotBlank()

    fun forPrompt(promptId: String?, templates: List<WorksheetTemplate>): WorksheetTemplate? =
        promptId?.let { id -> templates.find { id in it.prompts } }

    /** Entry ids are `{date}_{slot}`: a worksheet opened from a past check-in belongs to that day. */
    fun startDate(entryId: String?, today: String): String = entryId?.substringBefore('_') ?: today

    fun steps(template: WorksheetTemplate): List<WorksheetStep> = template.fields.flatMap { f ->
        listOfNotNull(
            WorksheetStep(f, f.label, f.hint),
            f.later?.let { WorksheetStep(f, it.label, it.hint, later = true) },
        )
    }

    fun rows(answers: JsonObject, field: WorksheetField): List<JsonObject> =
        (answers[field.id] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    fun rowName(row: JsonObject, field: WorksheetField): String = text(row, field.columns.first().id).trim()

    fun withRows(answers: JsonObject, field: WorksheetField, rows: List<JsonObject>) =
        JsonObject(answers + (field.id to JsonArray(rows)))

    private fun isBlank(row: JsonObject) =
        row.values.all { it is JsonNull || (it is JsonPrimitive && it.isString && it.content.isBlank()) }

    /** Answers as saved: rows that were added but never filled in are left out. */
    fun withoutBlankRows(answers: JsonObject, template: WorksheetTemplate): JsonObject =
        template.fields.filter { it.kind == "rows" && it.id in answers }
            .fold(answers) { a, f -> withRows(a, f, rows(a, f).filterNot(::isBlank)) }

    /** How many named rows still wait for their later ratings. */
    fun leftToRate(answers: JsonObject, template: WorksheetTemplate): Int = template.fields.sumOf { f ->
        val later = f.later?.columns.orEmpty()
        rows(answers, f).count { r -> rowName(r, f).isNotEmpty() && later.any { points(r, it.id) == null } }
    }

    fun row(w: WorksheetEntity, templates: List<WorksheetTemplate>): WorksheetRow {
        val template = templates.find { it.id == w.templateId }
        val answers = decode(w.answers)
        if (template == null || answers == null) return WorksheetRow(w.id, w.date, template?.name ?: UNKNOWN, "")
        return WorksheetRow(w.id, w.date, template.name, text(answers, template.titleField).trim(), leftToRate(answers, template))
    }

    fun splitDescription(field: WorksheetField, points: Int?): String =
        if (points == null) "Not set" else "${field.left} $points, ${field.right} ${100 - points}"

    /** Label and text of every answer, for a worksheet this version doesn't know. */
    fun readable(answers: JsonObject): List<Pair<String, String>> =
        answers.filterValues { it !is JsonNull }.map { (k, v) -> k.replace('_', ' ') to plain(v) }

    private fun plain(v: JsonElement): String = if (v is JsonPrimitive) v.content else v.toString()
}
