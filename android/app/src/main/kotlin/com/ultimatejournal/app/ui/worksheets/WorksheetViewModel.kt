package com.ultimatejournal.app.ui.worksheets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.core.WorksheetField
import com.ultimatejournal.app.core.WorksheetTemplate
import com.ultimatejournal.app.data.ContentRepository
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.ui.today.LocalClock
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

data class WorksheetForm(
    val date: String,
    val answers: JsonObject = JsonObject(emptyMap()),
    /** Null once loaded means a worksheet this version doesn't know: read-only. */
    val template: WorksheetTemplate? = null,
    val status: Status = Status.LOADING,
    val error: String? = null,
) {
    enum class Status { LOADING, LOAD_FAILED, EDITING, WRITING, DONE }
}

@HiltViewModel
class WorksheetViewModel @Inject constructor(
    private val repo: JournalRepository,
    content: ContentRepository,
    clock: Clock,
    handle: SavedStateHandle,
) : ViewModel() {
    private val existingId: String? = handle.get<String>("id")?.takeIf { it.isNotBlank() }
    // A new worksheet's id is fixed up front so repeated saves update one row.
    private val id: String = existingId ?: UUID.randomUUID().toString()
    val isNew: Boolean = existingId == null
    private val entryId: String? = handle.get<String>("entryId")?.takeIf { it.isNotBlank() }

    private val _form = MutableStateFlow(WorksheetForm(date = WorksheetLogic.startDate(entryId, LocalClock(clock).today())))
    val form: StateFlow<WorksheetForm> = _form.asStateFlow()

    /** The answers as loaded, to tell whether leaving would discard edits. */
    private var baseline = JsonObject(emptyMap())

    init {
        if (existingId == null) {
            val template = content.worksheets.find { it.id == handle.get<String>("templateId") }
            val status = if (template == null) WorksheetForm.Status.LOAD_FAILED else WorksheetForm.Status.EDITING
            _form.update { it.copy(template = template, status = status) }
        } else {
            // Load once; later DB emissions never overwrite in-progress edits.
            viewModelScope.launch {
                val w = runCatching { repo.worksheet(existingId) }.getOrNull()
                val answers = w?.let { WorksheetLogic.decode(it.answers) }
                if (w == null || answers == null) {
                    _form.update { it.copy(status = WorksheetForm.Status.LOAD_FAILED) }
                } else {
                    baseline = answers
                    _form.update { cur ->
                        cur.copy(
                            date = w.date, answers = answers, status = WorksheetForm.Status.EDITING,
                            template = content.worksheets.find { it.id == w.templateId },
                        )
                    }
                }
            }
        }
    }

    fun isDirty(f: WorksheetForm): Boolean = f.status == WorksheetForm.Status.EDITING && cleaned(f) != baseline

    private fun cleaned(f: WorksheetForm): JsonObject =
        f.template?.let { WorksheetLogic.withoutBlankRows(f.answers, it) } ?: f.answers

    fun canSave(f: WorksheetForm): Boolean =
        f.status == WorksheetForm.Status.EDITING && f.template != null && WorksheetLogic.canSave(f.template, f.answers)

    fun setText(field: String, value: String) = _form.update { it.copy(answers = WorksheetLogic.answer(it.answers, field, value)) }

    fun setPoints(field: String, value: Int) = _form.update { it.copy(answers = WorksheetLogic.answer(it.answers, field, value)) }

    fun setRows(field: WorksheetField, rows: List<JsonObject>) = _form.update { it.copy(answers = WorksheetLogic.withRows(it.answers, field, rows)) }

    fun save() {
        val f = _form.value
        val template = f.template
        if (template == null || !canSave(f)) return
        write("It wasn't saved. Try again.") { repo.saveWorksheet(id, template.id, f.date, cleaned(f).toString(), entryId) }
    }

    fun delete() {
        if (isNew || _form.value.status != WorksheetForm.Status.EDITING) return
        write("It wasn't deleted. Try again.") { repo.deleteWorksheet(id) }
    }

    private fun write(failure: String, block: suspend () -> Unit) {
        _form.update { it.copy(status = WorksheetForm.Status.WRITING, error = null) }
        viewModelScope.launch {
            try {
                block()
                _form.update { it.copy(status = WorksheetForm.Status.DONE) }
            } catch (e: Exception) {
                _form.update { it.copy(status = WorksheetForm.Status.EDITING, error = failure) }
            }
        }
    }
}
