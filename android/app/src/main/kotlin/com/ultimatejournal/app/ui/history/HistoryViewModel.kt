package com.ultimatejournal.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.data.ContentRepository
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.data.ThoughtRecordEntity
import com.ultimatejournal.app.ui.today.LocalClock
import com.ultimatejournal.app.ui.worksheets.WorksheetLogic
import com.ultimatejournal.app.ui.worksheets.WorksheetRow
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
    val worksheets: List<WorksheetRow> = emptyList(),
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel @Inject constructor(
    private val repo: JournalRepository,
    content: ContentRepository,
    clock: Clock,
) : ViewModel() {
    private val local = LocalClock(clock)
    private val today = MutableStateFlow(local.today())
    private val month = MutableStateFlow(HistoryLogic.currentMonth(today.value))

    val state: StateFlow<HistoryUi> = combine(month, today) { m, t -> m to t }
        .flatMapLatest { (m, t) ->
            val (first, last) = HistoryLogic.bounds(m)
            combine(
                repo.entriesBetween(first, last), repo.thoughtsBetween(first, last), repo.worksheetsBetween(first, last),
            ) { es, ts, ws ->
                val marks = es.map { EntryMark(it.date, it.slot, it.mood) }
                val days = HistoryLogic.days(
                    m, t, marks, ts.mapTo(HashSet()) { it.date }, ws.mapTo(HashSet()) { it.date },
                )
                HistoryUi(m, t, days, ts, ws.map { WorksheetLogic.row(it, content.worksheets) })
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUi(month.value, today.value))

    fun shift(n: Long) { month.value = HistoryLogic.shift(month.value, n) }

    /** Called when the screen comes back, in case the local day changed. */
    fun refreshToday() { today.value = local.today() }
}
