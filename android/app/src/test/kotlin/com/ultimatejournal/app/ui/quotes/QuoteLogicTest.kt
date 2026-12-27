package com.ultimatejournal.app.ui.quotes

import org.junit.Assert.assertEquals
import org.junit.Test

class QuoteLogicTest {
    @Test fun `the line under a quote matches the web`() {
        assertEquals("Seneca. Evening", QuoteLogic.detail("Seneca", "evening", true))
        assertEquals("Morning and evening. Paused", QuoteLogic.detail("", "both", false))
    }
}
