package com.ultimatejournal.app.ui.habits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.data.HabitCard
import com.ultimatejournal.app.data.JournalRepository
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HabitsUi(val cards: List<HabitCard>? = null, val showArchived: Boolean = false)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HabitsViewModel @Inject constructor(private val repo: JournalRepository, clock: Clock) : ViewModel() {
    private val local = LocalClock(clock)
    private val today = MutableStateFlow(local.today())
    private val showArchived = MutableStateFlow(false)

    val state: StateFlow<HabitsUi> = combine(today, showArchived) { t, a -> t to a }
        .flatMapLatest { (t, a) -> repo.habitCards(t, a).map { HabitsUi(it, a) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HabitsUi())

    /** Called when the screen comes back, in case the local day changed. */
    fun refreshToday() { today.value = local.today() }

    fun setShowArchived(on: Boolean) { showArchived.value = on }

    fun setArchived(id: String, archived: Boolean) { viewModelScope.launch { repo.setHabitArchived(id, archived) } }

    fun delete(id: String) { viewModelScope.launch { repo.deleteHabit(id) } }
}
