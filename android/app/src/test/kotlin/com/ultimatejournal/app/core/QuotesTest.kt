package com.ultimatejournal.app.core

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotesTest {
    @Test fun matchesPythonFixtures() {
        val cases = Json.parseToJsonElement(javaClass.getResource("/quotes.json")!!.readText()).jsonArray
        assertTrue(cases.size >= 60)
        for (c in cases) {
            val o = c.jsonObject
            val own = o["own"]!!.jsonArray.map { q ->
                fun s(key: String) = q.jsonObject[key]!!.jsonPrimitive.content
                Quotes.Own(s("id"), s("start_date"), s("created_at"))
            }
            val builtin = o["builtin"]!!.jsonArray.map { it.jsonPrimitive.content }
            assertEquals("case $o", o["expected"]!!.jsonPrimitive.contentOrNull, Quotes.pick(builtin, own, o["date"]!!.jsonPrimitive.content))
        }
    }

    @Test fun readsTheBuiltInQuotes() {
        val quotes = ContentParser.quotes(File("build/generated/content/assets/quotes.json").readText())
        assertEquals(listOf(30, 30), Slot.entries.map { s -> quotes.count { it.slot == s.key } })
        assertTrue(quotes.all { it.credit.startsWith(it.author + ", ") })
    }

    @Test fun creditSkipsWhatIsMissing() {
        assertEquals("", Quote("q", "both", "t", "").credit)
        assertEquals("Me", Quote("q", "both", "t", "Me").credit)
        assertEquals("Seneca, Letters 12", Quote("q", "evening", "t", "Seneca", "Letters 12").credit)
    }
}
