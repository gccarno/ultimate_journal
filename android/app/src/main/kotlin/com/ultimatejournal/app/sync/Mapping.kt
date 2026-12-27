package com.ultimatejournal.app.sync

import com.ultimatejournal.app.data.Schema
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Row <-> Firestore doc mapping, mirroring backend/app/cloud/mapping.py. Column tables come from [Schema]. */
object Mapping {
    val order = listOf("habits", "prompts", "entries", "checkins", "thought_records", "worksheets", "quotes")

    private val collections = mapOf(
        "entries" to "entries", "habits" to "habits", "checkins" to "checkins",
        "thought_records" to "thoughtRecords", "prompts" to "prompts", "worksheets" to "worksheets",
        "quotes" to "quotes",
    )

    val bools = setOf("deleted", "archived", "active")
    val floats = setOf("target", "value")
    val arrays = setOf("distortions")
    private val ints = setOf("mood", "per_week", "sort")

    fun collection(table: String): String =
        collections[table] ?: throw IllegalArgumentException("unknown table: $table")

    private fun columns(table: String): Map<String, Any?> =
        Schema.columns[table] ?: throw IllegalArgumentException("unknown table: $table")

    fun camel(col: String): String {
        val parts = col.split("_")
        return parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
    }

    private fun truthy(v: Any?) = when (v) {
        is Boolean -> v
        is Number -> v.toInt() != 0
        else -> v != null
    }

    fun toDoc(table: String, row: Map<String, Any?>): Map<String, Any?> {
        val doc = LinkedHashMap<String, Any?>()
        for (col in columns(table).keys) {
            var v = row[col]
            if (v != null) {
                v = when (col) {
                    in bools -> truthy(v)
                    in floats -> (v as Number).toDouble()
                    in arrays -> Json.parseToJsonElement(v as String).jsonArray.map { it.jsonPrimitive.content }
                    else -> v
                }
            }
            doc[camel(col)] = v
        }
        return doc
    }

    /**
     * Doc fields -> local row for [LocalStore.applyIfNewer]. Booleans become 0/1 Ints (the form Schema defaults use
     * and RoomLocalStore binds); `syncedAt` and unknown fields are dropped.
     */
    fun fromDoc(table: String, fields: Map<String, Any?>): Map<String, Any?> {
        val row = LinkedHashMap<String, Any?>()
        for ((col, default) in columns(table)) {
            val key = camel(col)
            val v = fields[key]
            if (v == null) {
                require(default !== Schema.REQUIRED) { "$table doc is missing '$key'" }
                row[col] = default
                continue
            }
            row[col] = when (col) {
                in bools -> if (truthy(v)) 1 else 0
                in floats -> (v as? Number)?.toDouble() ?: bad(table, key, v)
                in arrays -> {
                    val list = v as? List<*> ?: bad(table, key, v)
                    JsonArray(list.map { JsonPrimitive(it.toString()) }).toString()
                }
                in ints -> (v as? Number)?.toInt() ?: bad(table, key, v)
                else -> v as? String ?: bad(table, key, v)
            }
        }
        return row
    }

    private fun bad(table: String, key: String, v: Any?): Nothing =
        throw IllegalArgumentException("$table doc has a wrong type for '$key': ${v?.javaClass?.simpleName}")
}
