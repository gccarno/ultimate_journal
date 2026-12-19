package com.ultimatejournal.app.ui.prompts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.data.PromptEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The add-a-prompt form. Evening and reframing are the web's defaults. */
data class NewPrompt(
    val text: String = "",
    val slot: Slot = Slot.EVENING,
    val technique: String = "reframing",
    val error: String? = null,
)

@HiltViewModel
class PromptsViewModel @Inject constructor(private val repo: JournalRepository) : ViewModel() {
    val custom: StateFlow<List<PromptEntity>?> =
        repo.customPrompts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val builtin: List<Prompt> = repo.builtinPrompts

    private val _form = MutableStateFlow(NewPrompt())
    val form: StateFlow<NewPrompt> = _form.asStateFlow()

    fun editForm(change: (NewPrompt) -> NewPrompt) = _form.update { change(it).copy(error = null) }

    fun add() {
        val f = _form.value
        if (f.text.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.addPrompt(f.text, f.slot, f.technique) }
                .onSuccess { _form.update { it.copy(text = "") } }
                .onFailure { e -> _form.update { it.copy(error = e.message) } }
        }
    }

    fun setText(id: String, text: String) { viewModelScope.launch { runCatching { repo.editPrompt(id, text = text) } } }

    fun setActive(id: String, active: Boolean) { viewModelScope.launch { repo.editPrompt(id, active = active) } }

    fun delete(id: String) { viewModelScope.launch { repo.deletePrompt(id) } }
}
