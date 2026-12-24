package com.ultimatejournal.app.ui.today

import com.ultimatejournal.app.data.HabitEntity
import com.ultimatejournal.app.data.HabitRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.ultimatejournal.app.ui.theme.HabitColors
import org.junit.Test

class TodayLogicTest {
    private fun habit(
        kind: String, frequency: String, target: Double? = null, unit: String? = null, polarity: String = "good",
        id: String = "h",
    ) = HabitEntity(
        id = id, createdAt = "", updatedAt = "", deleted = false, dirty = false, device = "android",
        name = "H", kind = kind, unit = unit, target = target, frequency = frequency, perWeek = null,
        startDate = "2026-01-01", archived = false, sort = 0, polarity = polarity,
    )

    @Test fun `a date from History is never past today`() {
        assertEquals("2026-12-01", TodayLogic.clampDate("2026-12-01", "2026-12-12"))
        assertEquals("2026-12-12", TodayLogic.clampDate("2026-12-20", "2026-12-12"))
    }

    @Test fun canGoForward() {
        assertTrue(TodayLogic.canGoForward("2026-12-11", "2026-12-12"))
        assertFalse(TodayLogic.canGoForward("2026-12-12", "2026-12-12"))
        assertFalse(TodayLogic.canGoForward("2026-12-13", "2026-12-12"))
    }

    @Test fun stepperNeverBelowZero() {
        assertEquals(0.0, TodayLogic.stepperNext(0.0, -1.0), 0.0)
        assertEquals(1.0, TodayLogic.stepperNext(null, 1.0), 0.0)
        assertEquals(4.0, TodayLogic.stepperNext(5.0, -1.0), 0.0)
    }

    @Test fun habitLabels() {
        assertEquals("4-day streak", TodayLogic.habitLabel(HabitRow(habit("boolean", "daily"), 1.0, 4, 0 to 0)))
        assertEquals("3/5 this week", TodayLogic.habitLabel(HabitRow(habit("boolean", "weekly"), null, 0, 3 to 5)))
        assertEquals("5/8 glasses", TodayLogic.habitLabel(HabitRow(habit("numeric", "daily", 8.0, "glasses"), 5.0, 2, 0 to 0)))
        assertEquals("2.5/8 glasses", TodayLogic.habitLabel(HabitRow(habit("numeric", "daily", 8.0, "glasses"), 2.5, 2, 0 to 0)))
    }

    @Test fun badAndTrackingLabels() {
        assertEquals("5 clean days", TodayLogic.habitLabel(HabitRow(habit("boolean", "daily", polarity = "bad"), null, 5, 0 to 0)))
        assertEquals("1 clean day", TodayLogic.habitLabel(HabitRow(habit("boolean", "daily", polarity = "bad"), null, 1, 0 to 0)))
        assertEquals("2 clean weeks", TodayLogic.habitLabel(HabitRow(habit("boolean", "weekly", polarity = "bad"), null, 2, 1 to 2)))
        assertEquals(
            "45 / limit 60 min",
            TodayLogic.habitLabel(HabitRow(habit("numeric", "daily", 60.0, "min", polarity = "bad"), 45.0, 3, 0 to 0)),
        )
        assertEquals(
            "12 reps in the last 7 days",
            TodayLogic.habitLabel(HabitRow(habit("numeric", "daily", null, "reps"), 4.0, null, 0 to 0, total7 = 12.0)),
        )
    }

    @Test fun groupsSplitGoodThenBadKeepingOrder() {
        val a = HabitRow(habit("boolean", "daily", id = "a"), null, 0, 0 to 0)
        val b = HabitRow(habit("boolean", "daily", polarity = "bad", id = "b"), null, 0, 0 to 0)
        val c = HabitRow(habit("boolean", "daily", id = "c"), null, 0, 0 to 0)
        assertEquals(listOf(a, c) to listOf(b), TodayLogic.groups(listOf(a, b, c)))
    }

    @Test fun habitColorDefaults() {
        assertEquals("red", HabitColors.resolve("bad", null))
        assertEquals("green", HabitColors.resolve("good", null))
        assertEquals("green", HabitColors.resolve("good", "neon"))
        assertEquals("teal", HabitColors.resolve("bad", "teal"))
    }

    private val k = "2026-12-11_morning"

    @Test fun staleDayForAnotherKeyNeverSeeds() {
        assertNull(TodayLogic.seed(null, k, "2026-12-12_morning", "t1", 7, mapOf("intention" to "x"), "morning"))
    }

    @Test fun matchingDaySeedsFromStoredEntry() {
        val d = TodayLogic.seed(null, k, k, "t1", 7, mapOf("intention" to "x"), "morning")!!
        assertEquals(7, d.mood)
        assertEquals(mapOf("intention" to "x", "answer" to ""), d.fields)
        assertEquals("t1", d.baseUpdatedAt)
        assertFalse(d.touched)
    }

    @Test fun untouchedDraftReseedsWhenEntryArrives() {
        val blank = TodayLogic.seed(null, k, k, null, null, emptyMap(), "morning")!!
        val later = TodayLogic.seed(blank, k, k, "t1", 5, mapOf("answer" to "hi"), "morning")!!
        assertEquals(5, later.mood)
        assertEquals("hi", later.fields["answer"])
    }

    @Test fun unsavedEditIsNotReseeded() {
        val edited = TodayLogic.seed(null, k, k, null, null, emptyMap(), "morning")!!.withField("intention", "mine")
        assertNull(TodayLogic.seed(edited, k, k, "t5", 5, mapOf("intention" to "other"), "morning"))
    }

    @Test fun untouchedDraftIsNotReseededWhileASaveIsInFlight() {
        val d = TodayLogic.seed(null, k, k, "t1", null, emptyMap(), "morning")!!
        assertNull(TodayLogic.seed(d, k, k, "t5", 5, mapOf("intention" to "other"), "morning", saving = true))
    }

    // C1: once a save lands, the draft is clean again, so a newer remote edit replaces it on screen.
    @Test fun typeSaveThenRemoteApplyReseeds() {
        val typed = TodayLogic.seed(null, k, k, "t1", 3, mapOf("intention" to "old"), "morning")!!
            .withField("intention", "mine")
        val clean = TodayLogic.afterSave(typed, typed, "t2", 3, mapOf("intention" to "mine"))!!
        assertFalse(clean.touched)
        assertEquals("t2", clean.baseUpdatedAt)
        assertEquals("mine", clean.fields["intention"])
        // Our own write echoing back from Room changes nothing.
        assertNull(TodayLogic.seed(clean, k, k, "t2", 3, mapOf("intention" to "mine"), "morning"))
        // A newer edit from the web is shown, and a later local save would not resend the stale "mine".
        val remote = TodayLogic.seed(clean, k, k, "t3", 8, mapOf("intention" to "web", "answer" to "web a"), "morning")!!
        assertEquals("web", remote.fields["intention"])
        assertEquals(8, remote.mood)
        assertEquals("t3", remote.baseUpdatedAt)
        val next = remote.withField("answer", "phone a")
        assertEquals(SavePayload(8, false, mapOf("answer" to "phone a")), TodayLogic.savePayload(next))
    }

    @Test fun staleQueryResultAfterSaveDoesNotRevertTheDraft() {
        val typed = TodayLogic.seed(null, k, k, "2026-12-12T10:00:00.000Z", null, mapOf("answer" to "old"), "morning")!!
            .withField("answer", "new")
        val clean = TodayLogic.afterSave(typed, typed, "2026-12-12T10:05:00.000Z", null, mapOf("answer" to "new"))!!
        assertNull(TodayLogic.seed(clean, k, k, "2026-12-12T10:00:00.000Z", null, mapOf("answer" to "old"), "morning"))
    }

    @Test fun typeThenRemoteApplyMidDebounceKeepsEdit() {
        val typed = TodayLogic.seed(null, k, k, "t1", null, emptyMap(), "morning")!!.withField("answer", "mine")
        assertNull(TodayLogic.seed(typed, k, k, "t3", 8, mapOf("answer" to "web"), "morning"))
    }

    @Test fun keystrokesDuringSaveKeepTheDraftDirty() {
        val saved = TodayLogic.seed(null, k, k, "t1", null, emptyMap(), "morning")!!.withField("answer", "mi")
        val typingOn = saved.withField("answer", "mine")
        assertNull(TodayLogic.afterSave(typingOn, saved, "t2", null, mapOf("answer" to "mi")))
    }

    @Test fun savePayloadHasOnlyTouchedKeysAndFlagsMood() {
        val d = TodayLogic.seed(null, k, k, "t1", 4, mapOf("intention" to "old", "answer" to "old"), "morning")!!
            .withField("answer", "new")
        assertEquals(SavePayload(4, false, mapOf("answer" to "new")), TodayLogic.savePayload(d))
        val moody = d.withMood(9)
        assertEquals(SavePayload(9, true, mapOf("answer" to "new")), TodayLogic.savePayload(moody))
    }

    // C1 residual: a remote edit applied to another field while we typed is merged into the save; the clean draft
    // must show the stored row, not the draft's old copy of the untouched field and mood.
    @Test fun remoteApplyMidDebounceToAnotherFieldThenSaveShowsRemoteField() {
        val typed = TodayLogic.seed(null, k, k, "t1", 3, mapOf("intention" to "old", "answer" to "old"), "morning")!!
            .withField("answer", "mine")
        assertNull(TodayLogic.seed(typed, k, k, "t2", 8, mapOf("intention" to "web", "answer" to "old"), "morning"))
        val clean = TodayLogic.afterSave(typed, typed, "t3", 8, mapOf("intention" to "web", "answer" to "mine"))!!
        assertFalse(clean.touched)
        assertEquals("t3", clean.baseUpdatedAt)
        assertEquals(8, clean.mood)
        assertEquals(mapOf("intention" to "web", "answer" to "mine"), clean.fields)
    }

    // A web delete arrives as a newer deleted row: a clean draft goes blank instead of keeping the old text.
    @Test fun remoteDeleteBlanksACleanDraft() {
        val clean = TodayLogic.seed(null, k, k, "t1", 6, mapOf("intention" to "old", "answer" to "old"), "morning")!!
        val blank = TodayLogic.seed(clean, k, k, "t5", null, emptyMap(), "morning")!!
        assertNull(blank.mood)
        assertEquals(mapOf("intention" to "", "answer" to ""), blank.fields)
        assertEquals("t5", blank.baseUpdatedAt)
    }

    @Test fun rolloverMovesOnlyFromOldToday() {
        assertEquals("2026-12-13", TodayLogic.rollover("2026-12-12", "2026-12-12", "2026-12-13"))
        assertEquals("2026-12-10", TodayLogic.rollover("2026-12-10", "2026-12-12", "2026-12-13"))
    }
}
