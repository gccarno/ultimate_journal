package com.ultimatejournal.app.ui.quotes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.core.Quote
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.data.QuoteEntity
import com.ultimatejournal.app.data.QuoteInput
import com.ultimatejournal.app.ui.today.LocalClock
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NewQuote(val input: QuoteInput = QuoteInput(), val error: String? = null)

@HiltViewModel
class QuotesViewModel @Inject constructor(private val repo: JournalRepository, clock: Clock) : ViewModel() {
    private val local = LocalClock(clock)

    /** Null while loading. */
    val own: StateFlow<List<QuoteEntity>?> =
        repo.ownQuotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val builtin: List<Quote> = repo.builtinQuotes

    private val _form = MutableStateFlow(NewQuote())
    val form: StateFlow<NewQuote> = _form.asStateFlow()

    fun editForm(input: QuoteInput) = _form.update { NewQuote(input) }

    fun add() {
        val input = _form.value.input
        if (input.text.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.addQuote(input, local.today()) }
                .onSuccess { _form.value = NewQuote() }
                .onFailure { e -> _form.update { it.copy(error = e.message) } }
        }
    }

    fun save(id: String, input: QuoteInput) { viewModelScope.launch { runCatching { repo.editQuote(id, input) } } }

    fun setActive(id: String, active: Boolean) { viewModelScope.launch { repo.editQuote(id, active = active) } }

    fun delete(id: String) { viewModelScope.launch { repo.deleteQuote(id) } }
}
