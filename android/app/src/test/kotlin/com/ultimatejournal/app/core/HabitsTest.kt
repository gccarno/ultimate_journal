package com.ultimatejournal.app.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitsTest {
    private fun JsonElement.dbl(): Double? = if (this is JsonNull) null else jsonPrimitive.content.toDouble()
    private fun JsonElement.int(): Int? = if (this is JsonNull) null else jsonPrimitive.content.toInt()

    @Test fun matchesPythonFixtures() {
        val text = javaClass.getResource("/habits.json")!!.readText()
        val cases = Json.parseToJsonElement(text).jsonArray
        assertTrue(cases.size > 0)
        for (c in cases) {
            val o = c.jsonObject
            val s = o["spec"]!!.jsonObject
            val spec = HabitSpec(
                s["kind"]!!.jsonPrimitive.content, s["target"]!!.dbl(), s["frequency"]!!.jsonPrimitive.content,
                s["perWeek"]!!.int(), s["startDate"]!!.jsonPrimitive.content,
                s["polarity"]?.jsonPrimitive?.content ?: "good",
            )
            val values = o["values"]!!.jsonObject.mapValues { it.value.dbl()!! }
            val today = o["today"]!!.jsonPrimitive.content
            assertEquals("streak $o", o["streak"]!!.int(), Habits.currentStreak(spec, values, today))
            val w = o["week"]!!.jsonArray
            assertEquals("week $o", Pair(w[0].int()!!, w[1].int()!!), Habits.weekProgress(spec, values, today))
            assertEquals("met $o", o["met"]!!.jsonPrimitive.content.toBoolean(), Habits.isMet(spec, o["metValue"]!!.dbl()))
            assertEquals("total7 $o", o["total7"]!!.dbl()!!, Habits.recentTotal(values, today), 1e-9)
            val grid = o["grid"]!!.jsonArray.map { g ->
                val a = g.jsonArray
                Triple(a[0].jsonPrimitive.content, a[1].jsonPrimitive.content.toBoolean(), a[2].jsonPrimitive.content.toBoolean())
            }
            val got = Habits.completionGrid(spec, values, grid.first().first, today).map { Triple(it.date, it.met, it.beforeStart) }
            assertEquals("grid $o", grid, got)
        }
    }
}
