package com.ultimatejournal.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptWriteRulesTest {
    private val now = "2026-12-19T10:00:00.000Z"
    private val stored = PromptEntity(
        id = "p1", createdAt = "2026-12-01T00:00:00.000Z", updatedAt = "2026-12-01T00:00:00.000Z", deleted = false,
        dirty = false, device = "web", text = "Old", slot = "evening", technique = "values", active = true,
    )

    @Test fun `new prompt is active and stamped`() {
        val p = WriteRules.newPrompt("  What matters?  ", "morning", "values", now) { "id1" }
        assertEquals("id1", p.id); assertEquals("What matters?", p.text)
        assertEquals("morning", p.slot); assertEquals("values", p.technique)
        assertTrue(p.active); assertTrue(p.dirty); assertFalse(p.deleted)
        assertEquals(now, p.createdAt); assertEquals(now, p.updatedAt); assertEquals("android", p.device)
    }

    @Test fun `a prompt needs text`() {
        assertThrows(IllegalArgumentException::class.java) { WriteRules.newPrompt(" ", "morning", "values", now) { "x" } }
        assertThrows(IllegalArgumentException::class.java) { WriteRules.editPrompt(stored, text = "", active = null, now = now) }
    }

    @Test fun `edit changes only what is given`() {
        val t = WriteRules.editPrompt(stored, text = " New ", active = null, now = now)
        assertEquals("New", t.text); assertTrue(t.active)
        assertEquals("evening", t.slot); assertEquals("values", t.technique)
        assertEquals("2026-12-01T00:00:00.000Z", t.createdAt); assertEquals(now, t.updatedAt); assertTrue(t.dirty)
        val paused = WriteRules.editPrompt(stored, text = null, active = false, now = now)
        assertEquals("Old", paused.text); assertFalse(paused.active)
    }

    @Test fun `delete is soft`() {
        val d = WriteRules.deletePrompt(stored, now)
        assertTrue(d.deleted); assertTrue(d.dirty); assertEquals(now, d.updatedAt); assertEquals("Old", d.text)
    }
}
