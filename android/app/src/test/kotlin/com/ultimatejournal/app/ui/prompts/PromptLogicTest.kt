package com.ultimatejournal.app.ui.prompts

import org.junit.Assert.assertEquals
import org.junit.Test

class PromptLogicTest {
    @Test fun `labels match the web`() {
        assertEquals("Behavioral activation", PromptLogic.label("behavioral_activation"))
        assertEquals("Evening", PromptLogic.label("evening"))
        assertEquals("Evening, self compassion", PromptLogic.detail("evening", "self_compassion", true))
        assertEquals("Morning, values. Paused", PromptLogic.detail("morning", "values", false))
        assertEquals(8, PromptLogic.TECHNIQUES.size)
    }
}
