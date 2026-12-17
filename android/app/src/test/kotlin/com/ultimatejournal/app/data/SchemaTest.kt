package com.ultimatejournal.app.data

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemaTest {
    private fun roomTables(): Map<String, Set<String>> {
        // The newest exported schema is the one the app runs with.
        val latest = File("schemas/com.ultimatejournal.app.data.JournalDatabase").listFiles()!!
            .maxBy { it.nameWithoutExtension.toInt() }
        val text = latest.readText()
        val entities = Json.parseToJsonElement(text).jsonObject["database"]!!.jsonObject["entities"]!!.jsonArray
        return entities.associate { e ->
            val o = e.jsonObject
            o["tableName"]!!.jsonPrimitive.content to
                o["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }.toSet()
        }
    }

    @Test fun roomTablesMatchMappingPlusDirty() {
        val mapping = Json.parseToJsonElement(javaClass.getResource("/mapping.json")!!.readText())
            .jsonObject["columns"]!!.jsonObject
        val room = roomTables()
        assertTrue(mapping.isNotEmpty())
        for ((table, cols) in mapping) {
            assertEquals(table, cols.jsonObject.keys + "dirty", room[table])
        }
        assertTrue(room.containsKey("sync_meta"))
    }

    @Test fun schemaObjectMatchesMapping() {
        val mapping = Json.parseToJsonElement(javaClass.getResource("/mapping.json")!!.readText())
            .jsonObject["columns"]!!.jsonObject
        assertEquals(mapping.keys, Schema.columns.keys)
        for ((table, cols) in mapping) {
            assertEquals(table, cols.jsonObject.keys, Schema.columns[table]!!.keys)
        }
    }
}
