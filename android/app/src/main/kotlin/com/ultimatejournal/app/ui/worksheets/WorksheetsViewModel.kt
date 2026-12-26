package com.ultimatejournal.app.ui.worksheets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.core.Dates
import com.ultimatejournal.app.core.WorksheetTemplate
import com.ultimatejournal.app.data.ContentRepository
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.ui.today.LocalClock
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class WorksheetsViewModel @Inject constructor(repo: JournalRepository, content: ContentRepository, clock: Clock) : ViewModel() {
    val templates: List<WorksheetTemplate> = content.worksheets

    private val today = LocalClock(clock).today()

    /** The last 90 days, newest first. Null until loaded. */
    val recent: StateFlow<List<WorksheetRow>?> = repo.worksheetsBetween(Dates.shift(today, -89), "9999-12-31")
        .map { ws -> ws.reversed().map { WorksheetLogic.row(it, templates) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
