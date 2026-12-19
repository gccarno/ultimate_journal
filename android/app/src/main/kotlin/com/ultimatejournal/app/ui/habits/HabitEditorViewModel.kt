package com.ultimatejournal.app.ui.habits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.ui.today.LocalClock
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HabitEditorUi(
    val form: HabitForm = HabitForm(),
    val editing: Boolean = false,
    val loading: Boolean = false,
    /** The habit to edit is gone (deleted, maybe on another device). */
    val missing: Boolean = false,
    val error: String? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
)

@HiltViewModel
class HabitEditorViewModel @Inject constructor(
    private val repo: JournalRepository,
    clock: Clock,
    handle: SavedStateHandle,
) : ViewModel() {
    private val local = LocalClock(clock)
    private val id: String? = handle.get<String>("id")?.takeIf { it.isNotBlank() }
    /** The stored color, kept even when this version doesn't know it. */
    private var keptColor: String? = null
    private val _state = MutableStateFlow(HabitEditorUi(editing = id != null, loading = id != null))
    val state: StateFlow<HabitEditorUi> = _state.asStateFlow()

    init {
        id?.let { habitId ->
            viewModelScope.launch {
                val h = repo.habit(habitId)
                keptColor = h?.color
                _state.update {
                    if (h == null) it.copy(loading = false, missing = true) else it.copy(loading = false, form = HabitLogic.formFor(h))
                }
            }
        }
    }

    fun edit(change: (HabitForm) -> HabitForm) = _state.update { it.copy(form = change(it.form), error = null) }

    fun save() {
        val ui = _state.value
        if (ui.saving || ui.loading || ui.missing) return
        val input = HabitLogic.toInput(ui.form, keptColor).getOrElse { e -> _state.update { it.copy(error = e.message) }; return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val result = runCatching { if (id == null) repo.createHabit(input, local.today()) else repo.updateHabit(id, input) }
            _state.update {
                result.fold({ _ -> it.copy(saving = false, saved = true) }, { e -> it.copy(saving = false, error = e.message) })
            }
        }
    }
}
