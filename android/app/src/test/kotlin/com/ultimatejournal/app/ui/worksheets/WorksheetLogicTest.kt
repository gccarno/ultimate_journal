package com.ultimatejournal.app.ui.worksheets

import com.ultimatejournal.app.core.ContentParser
import com.ultimatejournal.app.data.WorksheetEntity
import com.ultimatejournal.app.data.WriteRules
import java.io.File
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorksheetLogicTest {
    private val templates = ContentParser.worksheets(File("build/generated/content/assets/worksheets.json").readText())
    private val weigh = templates.first { it.id == "weigh_it_up" }
    private val empty = JsonObject(emptyMap())

    private fun saved(answers: String, templateId: String = "weigh_it_up"): WorksheetEntity =
        WriteRules.worksheet(null, "w1", templateId, "2026-12-24", answers, "t1")

    /** A new field kind in the content file needs an input on the phone too. */
    @Test fun everyFieldKindIsDrawable() {
        val fields = templates.flatMap { it.fields }
        assertEquals(setOf("text", "split", "rows"), fields.map { it.kind }.toSet())
        for (f in fields.filter { it.kind == "rows" }) {
            assertEquals("text", f.columns.first().kind)
            for (c in f.columns + f.later?.columns.orEmpty()) assertTrue(c.id, c.kind in setOf("text", "rating"))
        }
        for (t in templates) assertEquals("text", t.fields.first { it.id == t.titleField }.kind)
    }

    private val predict = templates.first { it.id == "predict_and_compare" }
    private val activities = predict.fields.first { it.kind == "rows" }

    @Test fun aListWithLaterRatingsTakesTwoSteps() {
        assertEquals(
            listOf("What do you expect from the next few days?", "What will you try?", "How did it go?", "What do you notice?"),
            WorksheetLogic.steps(predict).map { it.label },
        )
        assertEquals(weigh.fields.size, WorksheetLogic.steps(weigh).size)
    }

    @Test fun onlyNamedUnratedRowsAreLeftToRate() {
        val a = WorksheetLogic.decode(
            """{"activities":[{"activity":"Walk","actual":60},{"activity":"Cook"},{"activity":"Read","actual":null},{"activity":" ","expected":5}]}""",
        )!!
        assertEquals(2, WorksheetLogic.leftToRate(a, predict))
        assertEquals(0, WorksheetLogic.leftToRate(empty, predict))
    }

    @Test fun savingDropsBlankRowsAndKeepsUnknownColumns() {
        val a = WorksheetLogic.decode("""{"expectation":"x","activities":[{"activity":"Walk","added_later":"keep"},{},{"activity":" ","actual":null}]}""")!!
        val rated = WorksheetLogic.withRows(a, activities, WorksheetLogic.rows(a, activities).mapIndexed { i, r ->
            if (i == 0) WorksheetLogic.answer(r, "actual", 60) else r
        })
        assertEquals(
            """{"expectation":"x","activities":[{"activity":"Walk","added_later":"keep","actual":60}]}""",
            WorksheetLogic.withoutBlankRows(rated, predict).toString(),
        )
        assertEquals(empty, WorksheetLogic.withoutBlankRows(empty, predict))
    }

    @Test fun listTextSaysWhatIsLeft() {
        val w = saved("""{"expectation":"No fun","activities":[{"activity":"Walk"}]}""", "predict_and_compare")
        val row = WorksheetLogic.row(w, templates)
        assertEquals("No fun", row.title)
        assertEquals("Predict and compare, 2026-12-24, 1 left to rate", row.detail)
        assertEquals("2026-12-24", WorksheetLogic.row(saved("{}"), templates).detail)
    }

    @Test fun aPromptFindsItsWorksheet() {
        assertEquals("weigh_it_up", WorksheetLogic.forPrompt("m-reframing-04", templates)?.id)
        assertNull(WorksheetLogic.forPrompt("m-gratitude-01", templates))
        assertNull(WorksheetLogic.forPrompt(null, templates))
    }

    @Test fun aWorksheetFromACheckInKeepsItsDayAndEntry() {
        assertEquals("2026-12-09", WorksheetLogic.startDate("2026-12-09_evening", "2026-12-24"))
        assertEquals("2026-12-24", WorksheetLogic.startDate(null, "2026-12-24"))
        val first = WriteRules.worksheet(null, "w1", "weigh_it_up", "2026-12-09", "{}", "t1", "2026-12-09_evening")
        assertEquals("2026-12-09_evening", first.entryId)
        assertEquals("2026-12-09_evening", WriteRules.worksheet(first, "w1", "weigh_it_up", "2026-12-09", "{}", "t2").entryId)
    }

    @Test fun savingNeedsTheSubject() {
        assertFalse(WorksheetLogic.canSave(weigh, empty))
        assertFalse(WorksheetLogic.canSave(weigh, WorksheetLogic.answer(empty, "subject", "  ")))
        assertTrue(WorksheetLogic.canSave(weigh, WorksheetLogic.answer(empty, "subject", "Perfection")))
    }

    @Test fun editsKeepAnswersThisVersionDoesNotKnow() {
        val loaded = WorksheetLogic.decode("""{"subject":"a","added_later":["x",1]}""")!!
        val edited = WorksheetLogic.answer(WorksheetLogic.answer(loaded, "subject", "b"), "balance", 35)
        assertEquals("""{"subject":"b","added_later":["x",1],"balance":35}""", edited.toString())
    }

    @Test fun pointsAreNumbersFromZeroToAHundred() {
        val a = WorksheetLogic.decode("""{"ok":0,"high":101,"text":"35","none":null}""")!!
        assertEquals(0, WorksheetLogic.points(a, "ok"))
        for (id in listOf("high", "text", "none", "missing")) assertNull(id, WorksheetLogic.points(a, id))
    }

    @Test fun rowShowsNameAndSubject() {
        val row = WorksheetLogic.row(saved("""{"subject":"Perfection"}"""), templates)
        assertEquals(WorksheetRow("w1", "2026-12-24", "Weigh it up", "Perfection"), row)
    }

    @Test fun unknownOrCorruptWorksheetsStillList() {
        assertEquals("Unknown worksheet", WorksheetLogic.row(saved("""{"subject":"x"}""", "from_the_future"), templates).name)
        assertEquals("", WorksheetLogic.row(saved("not json"), templates).subject)
        assertNull(WorksheetLogic.decode("[1]"))
    }

    @Test fun unknownWorksheetIsReadable() {
        val a = WorksheetLogic.decode("""{"big_question":"why","rating":3,"skipped":null}""")!!
        assertEquals(listOf("big question" to "why", "rating" to "3"), WorksheetLogic.readable(a))
    }

    @Test fun saveKeepsCreatedAtAndMarksDirty() {
        val first = saved("{}").copy(dirty = false, device = "web")
        val again = WriteRules.worksheet(first, "w1", "weigh_it_up", "2026-12-24", """{"subject":"b"}""", "t2")
        assertEquals("t1", again.createdAt)
        assertEquals("t2", again.updatedAt)
        assertTrue(again.dirty)
        assertEquals("android", again.device)
        val gone = WriteRules.deleteWorksheet(again.copy(dirty = false), "t3")
        assertTrue(gone.deleted && gone.dirty)
        assertEquals("t3", gone.updatedAt)
    }
}
