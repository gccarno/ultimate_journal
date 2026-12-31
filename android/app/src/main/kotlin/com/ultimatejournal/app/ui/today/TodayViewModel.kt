package com.ultimatejournal.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.core.Dates
import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Quote
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.core.WorksheetTemplate
import com.ultimatejournal.app.data.ContentRepository
import com.ultimatejournal.app.data.DayState
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.ui.worksheets.WorksheetLogic
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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
    val promptId: String? get() = if (day?.entry != null) day.entry.promptId else day?.suggestedPrompt?.id
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel @Inject constructor(
    private val repo: JournalRepository,
    private val content: ContentRepository,
    clock: Clock,
) : ViewModel() {
    /** The worksheet that goes with a prompt, if there is one. */
    fun worksheetFor(promptId: String?): WorksheetTemplate? = WorksheetLogic.forPrompt(promptId, content.worksheets)

    // The app clock is UTC (for timestamps); dates and the default slot are local, in the zone current at each call.
    private val local = LocalClock(clock)
    private val todayFlow = MutableStateFlow(local.today())
    private val today get() = todayFlow.value

    private val date = MutableStateFlow(todayFlow.value)
    private val slot = MutableStateFlow(local.defaultSlot())
    private val draft = MutableStateFlow<Draft?>(null)
    private var saveJob: Job? = null
    /** Saves currently writing (all on the main thread). */
    private var inFlight = 0
    /** The latest day state loaded, so a save that finishes can catch up with rows that arrived meanwhile. */
    private var latestDay: Pair<String, DayState>? = null

    private fun key(d: String, s: Slot) = "${d}_${s.key}"

    private val dayFlow = combine(date, slot) { d, s -> d to s }.flatMapLatest { (d, s) -> repo.day(d, s).map { key(d, s) to it } }

    /** Kept apart from [state]: the quote has nothing to do with drafts or saving. */
    val quote: StateFlow<Quote?> = combine(date, slot) { d, s -> d to s }.flatMapLatest { (d, s) -> repo.quote(d, s) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<TodayUi> = combine(date, slot, dayFlow, draft, todayFlow) { d, s, keyed, dr, today ->
        val day = keyed.second.takeIf { keyed.first == key(d, s) }
        // dayFlow can briefly lag date/slot; only trust a day state that matches.
        val current = dr?.takeIf { it.key == key(d, s) }
        TodayUi(d, today, s, day, current?.mood, current?.fields ?: emptyMap())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi(todayFlow.value, todayFlow.value, slot.value, null, null, emptyMap()))

    init {
        // Seed the draft from the stored entry; a clean draft follows newer stored versions (e.g. pulled by sync).
        viewModelScope.launch {
            dayFlow.collect { keyed ->
                latestDay = keyed
                reseed(keyed)
            }
        }
    }

    private fun reseed(keyed: Pair<String, DayState>) {
        val (dayKey, day) = keyed
        TodayLogic.seed(
            draft.value, key(date.value, slot.value), dayKey, day.entryVersion, day.entry?.mood,
            TodayLogic.parseFields(day.entry?.fields), slot.value.key, saving = inFlight > 0,
        )?.let { draft.value = it }
    }

    /** Re-reads the local date (ON_START, reminder intent); a screen on the old "today" moves to the new one. */
    fun refreshToday() {
        val old = todayFlow.value
        val new = local.today()
        if (new == old) return
        flush()
        todayFlow.value = new
        date.value = TodayLogic.rollover(date.value, old, new)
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

    /** Opens a day picked in History (never past today). */
    fun openDate(d: String) = moveTo(TodayLogic.clampDate(d, today))

    private fun moveTo(d: String) {
        if (d == date.value) return
        flush()
        date.value = d
    }

    fun onMood(mood: Int) = edit { it.withMood(mood) }

    fun onField(key: String, text: String) = edit { it.withField(key, text) }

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
        val shown: Prompt? = state.value.day?.suggestedPrompt
        val payload = TodayLogic.savePayload(dr)
        inFlight++
        val saved = try {
            repo.saveEntry(d, s, payload.mood, payload.moodChanged, payload.fields, shown)
        } finally {
            inFlight--
        }
        // Saved: the draft is clean again (unless typing continued), so later sync pulls can replace it.
        TodayLogic.afterSave(draft.value, dr, saved.updatedAt, saved.mood, TodayLogic.parseFields(saved.fields))?.let { clean ->
            draft.value = clean
            latestDay?.let(::reseed)
        }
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
