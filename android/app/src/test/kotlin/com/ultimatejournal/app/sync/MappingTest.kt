package com.ultimatejournal.app.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.ultimatejournal.app.data.Schema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingTest {
    private val fixture = Json.parseToJsonElement(javaClass.getResource("/mapping.json")!!.readText()).jsonObject

    private fun sample(table: String): Map<String, Any?> {
        val row = mutableMapOf<String, Any?>()
        for ((col, d) in Schema.columns.getValue(table)) {
            row[col] = when {
                col in setOf("deleted", "archived", "active") -> 0
                col == "target" || col == "value" -> 2.5
                col == "distortions" -> """["all-or-nothing","mind-reading"]"""
                col == "per_week" || col == "mood" || col == "sort" -> 3
                d === Schema.REQUIRED -> "x-$col"
                d == null -> "n-$col"
                else -> d
            }
        }
        return row
    }

    @Test fun roundTripEveryTable() {
        for (table in Mapping.order) {
            val row = sample(table)
            val back = Mapping.fromDoc(table, Mapping.toDoc(table, row))
            assertEquals(table, row, back)
        }
    }

    @Test fun docWithoutPolarityIsGood() {
        val doc = Mapping.toDoc("habits", sample("habits") + mapOf("polarity" to "bad", "color" to "blue"))
        assertEquals("bad", doc["polarity"])
        assertEquals("blue", doc["color"])
        val row = Mapping.fromDoc("habits", doc - "polarity" - "color")
        assertEquals("good", row["polarity"])
        assertEquals(null, row["color"])
    }

    @Test fun fromDocCoercesLongsAndDoubles() {
        val habit = mapOf("id" to "h", "createdAt" to "a", "updatedAt" to "b", "name" to "n", "kind" to "boolean",
            "frequency" to "weekly", "startDate" to "2026-01-01", "target" to 8L, "perWeek" to 3.0)
        val row = Mapping.fromDoc("habits", habit)
        assertEquals(8.0, row["target"])
        assertEquals(3, row["per_week"])
        val entry = mapOf("id" to "e", "createdAt" to "a", "updatedAt" to "b", "date" to "d", "slot" to "morning", "mood" to 7L)
        assertEquals(7, Mapping.fromDoc("entries", entry)["mood"])
    }

    @Test fun fromDocMissingRequiredThrows() {
        assertThrows(IllegalArgumentException::class.java) { Mapping.fromDoc("habits", mapOf("id" to "h")) }
    }

    @Test fun fromDocDropsSyncedAtAndFillsDefaults() {
        val doc = mapOf("id" to "p", "createdAt" to "a", "updatedAt" to "b", "text" to "t", "slot" to "morning",
            "technique" to "x", "syncedAt" to "ts")
        val row = Mapping.fromDoc("prompts", doc)
        assertEquals(1, row["active"]); assertEquals("web", row["device"]); assertEquals(0, row["deleted"])
        assertTrue("syncedAt" !in row && "synced_at" !in row)
    }

    @Test fun toDocDistortionsIsAList() {
        val doc = Mapping.toDoc("thought_records", sample("thought_records"))
        assertEquals(listOf("all-or-nothing", "mind-reading"), doc["distortions"])
        assertEquals(false, doc["deleted"])
        assertTrue(doc.containsKey("automaticThought"))
    }

    @Test fun toDocKeepsNulls() {
        val doc = Mapping.toDoc("habits", mapOf("id" to "h", "target" to null, "archived" to true))
        assertTrue(doc.containsKey("target")); assertEquals(null, doc["target"])
        assertEquals(true, doc["archived"])
    }

    @Test fun mappingColumnsMatchFixture() {
        assertEquals(fixture["collections"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content },
            Mapping.order.associateWith { Mapping.collection(it) })
        assertEquals(fixture["order"]!!.jsonArray.map { it.jsonPrimitive.content }, Mapping.order)
        assertEquals(fixture["bools"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet(), Mapping.bools)
        assertEquals(fixture["floats"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet(), Mapping.floats)
        assertEquals(fixture["arrays"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet(), Mapping.arrays)
    }
}
