package com.ultimatejournal.app.ui.thought

import com.ultimatejournal.app.data.Emotion
import com.ultimatejournal.app.data.ThoughtInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThoughtLogicTest {
    private fun input(thought: String = "I will fail", emotions: List<Emotion> = listOf(Emotion("anxious", 70, 30))) =
        ThoughtInput("2026-12-12", null, "", thought, emotions, emptyList(), "", "", "")

    @Test fun blankThoughtCannotSave() = assertFalse(ThoughtLogic.canSave(input(thought = "  ")))
    @Test fun outOfRangeEmotionCannotSave() =
        assertFalse(ThoughtLogic.canSave(input(emotions = listOf(Emotion("sad", 101)))))
    @Test fun blankEmotionNameCannotSave() =
        assertFalse(ThoughtLogic.canSave(input(emotions = listOf(Emotion(" ", 10)))))
    @Test fun badAfterCannotSave() =
        assertFalse(ThoughtLogic.canSave(input(emotions = listOf(Emotion("sad", 10, 101)))))
    @Test fun validCanSave() = assertTrue(ThoughtLogic.canSave(input()))

    @Test fun clampRating() {
        assertNull(ThoughtLogic.clampRating("150"))
        assertNull(ThoughtLogic.clampRating(""))
        assertEquals(40, ThoughtLogic.clampRating("40"))
    }

    @Test fun knownDistortionsDropsUnknown() = assertEquals(
        listOf("labeling", "mind_reading"),
        ThoughtLogic.knownDistortions(listOf("labeling", "bogus", "mind_reading"), setOf("labeling", "mind_reading")),
    )

    @Test fun preservedUnknownIdsKeptAfterKnown() = assertEquals(
        listOf("labeling", "future_thing"),
        ThoughtLogic.knownDistortions(listOf("labeling", "bogus"), setOf("labeling"), listOf("future_thing", "labeling")),
    )

    @Test fun corruptJsonFallsBackToEmpty() {
        assertEquals(emptyList<Emotion>(), ThoughtLogic.decodeEmotions("not json"))
        assertEquals(emptyList<String>(), ThoughtLogic.decodeIds("{\"a\":1}"))
        assertEquals(listOf("a"), ThoughtLogic.decodeIds("[\"a\"]"))
        assertEquals(listOf(Emotion("x", 5, null)), ThoughtLogic.decodeEmotions("[{\"name\":\"x\",\"before\":5}]"))
    }
}
