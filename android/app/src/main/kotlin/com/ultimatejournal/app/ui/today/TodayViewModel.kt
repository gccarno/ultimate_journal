package com.ultimatejournal.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.core.Dates
import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.data.DayState
import com.ultimatejournal.app.data.JournalRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TodayUi(
    val date: String,
    val today: String,
    val slot: Slot,
    val day: DayState?,
    val mood: Int?,
    val fields: Map<String, String>,
) {
    val canGoForward get() = TodayLogic.canGoForward(date, today)
    /** The pinned prompt text of a saved entry, else the suggestion. */
    val promptText: String? get() = day?.entry?.promptText ?: day?.suggestedPrompt?.text
}

private data class Draft(val key: String, val mood: Int?, val fields: Map<String, String>)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel @Inject constructor(
    private val repo: JournalRepository,
    clock: Clock,
) : ViewModel() {
    // The app clock is UTC (for timestamps); dates and the default slot are local.
    private val local = clock.withZone(ZoneId.systemDefault())
    private val today = LocalDate.now(local).toString()

    private val date = MutableStateFlow(today)
    private val slot = MutableStateFlow(Dates.defaultSlot(LocalTime.now(local)))
    private val draft = MutableStateFlow<Draft?>(null)
    private var saveJob: Job? = null

    private fun key(d: String, s: Slot) = "${d}_${s.key}"

    private val dayFlow = combine(date, slot) { d, s -> d to s }.flatMapLatest { (d, s) -> repo.day(d, s) }

    val state: StateFlow<TodayUi> = combine(date, slot, dayFlow, draft) { d, s, day, dr ->
        // dayFlow can briefly lag date/slot; only trust a day state that matches.
        val current = dr?.takeIf { it.key == key(d, s) }
        TodayUi(d, today, s, day, current?.mood, current?.fields ?: emptyMap())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi(today, today, slot.value, null, null, emptyMap()))

    init {
        // Seed the draft from the stored entry the first time a (date, slot) loads.
        viewModelScope.launch {
            combine(date, slot, dayFlow) { d, s, day -> Triple(d, s, day) }.collect { (d, s, day) ->
                val k = key(d, s)
                val entryMatches = day.entry == null || day.entry.id == k
                if (entryMatches && draft.value?.key != k) {
                    val stored = TodayLogic.parseFields(day.entry?.fields)
                    draft.value = Draft(k, day.entry?.mood, TodayLogic.fieldKeys(s.key).associateWith { stored[it] ?: "" })
                }
            }
        }
    }

    fun setSlot(s: Slot) {
        if (s == slot.value) return
        flush()
        slot.value = s
    }

    fun prevDay() = moveTo(Dates.shift(date.value, -1))

    fun nextDay() {
        if (TodayLogic.canGoForward(date.value, today)) moveTo(Dates.shift(date.value, 1))
    }

    private fun moveTo(d: String) {
        flush()
        date.value = d
    }

    fun onMood(mood: Int) = edit { it.copy(mood = mood) }

    fun onField(key: String, text: String) = edit { it.copy(fields = it.fields + (key to text)) }

    private fun edit(change: (Draft) -> Draft) {
        val current = draft.value ?: return
        if (current.key != key(date.value, slot.value)) return
        draft.value = change(current)
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            save()
        }
    }

    /** Saves any pending edit now (leaving the day/tab or the screen). */
    fun flush() {
        if (saveJob?.isActive == true) {
            saveJob?.cancel()
            val d = date.value
            val s = slot.value
            viewModelScope.launch { save(d, s) }
        }
    }

    private suspend fun save(d: String = date.value, s: Slot = slot.value) {
        val dr = draft.value?.takeIf { it.key == key(d, s) } ?: return
        val day = state.value.day
        val shown: Prompt? = day?.suggestedPrompt
        val existing = TodayLogic.parseFields(day?.entry?.fields)
        repo.saveEntry(d, s, dr.mood, existing + dr.fields, shown)
    }

    fun toggle(habitId: String) {
        val row = state.value.day?.habits?.firstOrNull { it.habit.id == habitId } ?: return
        viewModelScope.launch { repo.checkIn(habitId, date.value, if ((row.value ?: 0.0) > 0.0) 0.0 else 1.0) }
    }

    fun step(habitId: String, delta: Double) {
        val row = state.value.day?.habits?.firstOrNull { it.habit.id == habitId } ?: return
        viewModelScope.launch { repo.checkIn(habitId, date.value, TodayLogic.stepperNext(row.value, delta)) }
    }

    companion object {
        const val SAVE_DEBOUNCE_MS = 800L
    }
}
