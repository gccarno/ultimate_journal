package com.ultimatejournal.app.ui.thought

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.data.ThoughtRecordEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class ThoughtListViewModel @Inject constructor(repo: JournalRepository, clock: Clock) : ViewModel() {
    val records: StateFlow<List<ThoughtRecordEntity>> =
        repo.recentThoughts(LocalDate.now(clock.withZone(ZoneId.systemDefault())).toString())
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}
