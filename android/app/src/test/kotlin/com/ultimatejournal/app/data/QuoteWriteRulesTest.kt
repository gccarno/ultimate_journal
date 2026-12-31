package com.ultimatejournal.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteWriteRulesTest {
    private val quote = WriteRules.newQuote(QuoteInput(" Look within. ", " Marcus ", "evening"), "2026-12-27", "t1") { "q1" }

    @Test fun newQuoteIsTrimmedDatedAndDirty() {
        assertEquals("Look within.", quote.text)
        assertEquals("Marcus", quote.author)
        assertEquals("evening", quote.slot)
        assertEquals("2026-12-27", quote.startDate)
        assertTrue(quote.active && quote.dirty && !quote.deleted)
    }

    @Test fun editKeepsWhatWasNotSent() {
        val synced = quote.copy(dirty = false)
        val paused = WriteRules.editQuote(synced, null, false, "t2")
        assertEquals(synced.copy(active = false, dirty = true, updatedAt = "t2"), paused)
        val edited = WriteRules.editQuote(paused, QuoteInput("New", "", "both"), null, "t3")
        assertEquals(paused.copy(text = "New", author = "", slot = "both", updatedAt = "t3"), edited)
        assertFalse(edited.active)
    }

    @Test fun blankTextIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { WriteRules.newQuote(QuoteInput(" "), "2026-12-27", "t") { "q" } }
        assertThrows(IllegalArgumentException::class.java) { WriteRules.editQuote(quote, QuoteInput(""), null, "t") }
    }

    @Test fun deleteIsSoft() {
        val gone = WriteRules.deleteQuote(quote.copy(dirty = false), "t2")
        assertTrue(gone.deleted && gone.dirty)
        assertEquals("t2", gone.updatedAt)
    }
}
