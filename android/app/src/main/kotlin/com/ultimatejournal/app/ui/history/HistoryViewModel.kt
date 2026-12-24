package com.ultimatejournal.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.data.ThoughtRecordEntity
import com.ultimatejournal.app.ui.today.LocalClock
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

data class HistoryUi(
    val month: String,
    val today: String,
    val days: List<CalDay>? = null,
    val thoughts: List<ThoughtRecordEntity> = emptyList(),
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel @Inject constructor(private val repo: JournalRepository, clock: Clock) : ViewModel() {
    private val local = LocalClock(clock)
    private val today = MutableStateFlow(local.today())
    private val month = MutableStateFlow(HistoryLogic.currentMonth(today.value))

    val state: StateFlow<HistoryUi> = combine(month, today) { m, t -> m to t }
        .flatMapLatest { (m, t) ->
            val (first, last) = HistoryLogic.bounds(m)
            combine(repo.entriesBetween(first, last), repo.thoughtsBetween(first, last)) { es, ts ->
                val marks = es.map { EntryMark(it.date, it.slot, it.mood) }
                HistoryUi(m, t, HistoryLogic.days(m, t, marks, ts.mapTo(HashSet()) { it.date }), ts)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUi(month.value, today.value))

    fun shift(n: Long) { month.value = HistoryLogic.shift(month.value, n) }

    /** Called when the screen comes back, in case the local day changed. */
    fun refreshToday() { today.value = local.today() }
}
