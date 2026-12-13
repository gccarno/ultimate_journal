package com.ultimatejournal.app.ui.settings

import android.app.Activity
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.auth.AuthRepository
import com.ultimatejournal.app.auth.SignedInUser
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.notify.ReminderPrefs
import com.ultimatejournal.app.notify.ReminderScheduler
import com.ultimatejournal.app.sync.SyncScheduler
import com.ultimatejournal.app.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncLine(val text: String = "", val error: String? = null)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val status: SyncStatus,
    private val syncScheduler: SyncScheduler,
    private val prefs: ReminderPrefs,
    private val reminders: ReminderScheduler,
    private val clock: Clock,
) : ViewModel() {
    val user: StateFlow<SignedInUser?> = auth.user
    val syncConfigured: Boolean = auth.webClientId != null
    val pending: StateFlow<Int> = status.pending.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val syncLine = MutableStateFlow(SyncLine())
    val message = MutableStateFlow<String?>(null)
    val enabled = MutableStateFlow(prefs.enabled)
    val morning = MutableStateFlow(prefs.time(Slot.MORNING))
    val evening = MutableStateFlow(prefs.time(Slot.EVENING))

    init { refreshSync() }

    fun refreshSync() {
        viewModelScope.launch {
            syncLine.value = SyncLine(SyncStatus.describe(status.lastSync(), clock.instant()), status.lastError())
        }
    }

    fun signIn(activity: Activity) {
        viewModelScope.launch {
            auth.signIn(activity).onFailure { e ->
                var cause: Throwable? = e
                while (cause != null && cause !is GetCredentialCancellationException) cause = cause.cause
                message.value = if (cause != null) null else "Sign-in failed: ${e.message ?: "unknown error"}"
            }
        }
    }

    fun signOut() = auth.signOut()

    fun syncNow() {
        syncScheduler.now()
        message.value = "Sync requested"
        refreshSync()
    }

    fun setEnabled(on: Boolean) {
        prefs.enabled = on
        enabled.value = on
        reminders.scheduleAll()
    }

    fun setTime(slot: Slot, time: LocalTime) {
        prefs.setTime(slot, time)
        (if (slot == Slot.MORNING) morning else evening).value = time
        reminders.schedule(slot)
    }

    fun messageShown() { message.value = null }
}
