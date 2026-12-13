package com.ultimatejournal.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkeletonTest {
    @Test
    fun `assets content is copied`() {
        val file = File("build/generated/content/assets/prompts.json")
        assertTrue("missing ${file.absolutePath}", file.exists())
        assertTrue(Json.parseToJsonElement(file.readText()).jsonArray.isNotEmpty())
    }

    @Test
    fun `fixtures on classpath`() {
        assertNotNull(javaClass.getResource("/rotation.json"))
    }
}
