package com.ultimatejournal.app.ui.worksheets

import com.ultimatejournal.app.core.WorksheetField
import com.ultimatejournal.app.core.WorksheetTemplate
import com.ultimatejournal.app.data.WorksheetEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** A saved worksheet as a list shows it. [subject] is blank when the worksheet is unknown here or has none. */
data class WorksheetRow(val id: String, val date: String, val name: String, val subject: String)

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

    fun row(w: WorksheetEntity, templates: List<WorksheetTemplate>): WorksheetRow {
        val template = templates.find { it.id == w.templateId }
        val subject = template?.let { t -> decode(w.answers)?.let { text(it, t.titleField) } }.orEmpty()
        return WorksheetRow(w.id, w.date, template?.name ?: UNKNOWN, subject.trim())
    }

    fun splitDescription(field: WorksheetField, points: Int?): String =
        if (points == null) "Not set" else "${field.left} $points, ${field.right} ${100 - points}"

    /** Label and text of every answer, for a worksheet this version doesn't know. */
    fun readable(answers: JsonObject): List<Pair<String, String>> =
        answers.filterValues { it !is JsonNull }.map { (k, v) -> k.replace('_', ' ') to plain(v) }

    private fun plain(v: JsonElement): String = if (v is JsonPrimitive) v.content else v.toString()
}
