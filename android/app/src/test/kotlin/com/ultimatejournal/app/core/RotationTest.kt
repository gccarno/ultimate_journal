package com.ultimatejournal.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationTest {
    @Test fun matchesPythonFixtures() {
        val text = javaClass.getResource("/rotation.json")!!.readText()
        val cases = Json.parseToJsonElement(text).jsonArray
        assertTrue(cases.size > 0)
        for (c in cases) {
            val o = c.jsonObject
            val candidates = o["candidates"]!!.jsonArray.map { Prompt(it.jsonPrimitive.content, "t", "morning", "x") }
            val lastUsed = o["lastUsed"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
            val exp = o["expected"]!!.let { if (it is JsonNull) null else it.jsonPrimitive.content }
            assertEquals("case $o", exp, Rotation.pick(candidates, lastUsed, o["date"]!!.jsonPrimitive.content)?.id)
        }
    }
}
