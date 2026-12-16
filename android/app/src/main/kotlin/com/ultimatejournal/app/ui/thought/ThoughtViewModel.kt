package com.ultimatejournal.app.ui.thought

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultimatejournal.app.data.ContentRepository
import com.ultimatejournal.app.data.Emotion
import com.ultimatejournal.app.data.JournalRepository
import com.ultimatejournal.app.data.ThoughtInput
import com.ultimatejournal.app.core.Distortion
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Emotion ratings are kept as text while editing so partial input survives; "before" starts at 50 like the web. */
data class EmotionRow(val name: String = "", val before: String = DEFAULT_BEFORE, val after: String = "") {
    companion object {
        const val DEFAULT_BEFORE = "50"
    }
}

data class ThoughtForm(
    val date: String,
    val entryId: String?,
    val situation: String = "",
    val automaticThought: String = "",
    val emotions: List<EmotionRow> = listOf(EmotionRow()),
    val distortions: List<String> = emptyList(),
    val evidenceFor: String = "",
    val evidenceAgainst: String = "",
    val balancedThought: String = "",
    val loading: Boolean = false,
    /** An existing record could not be loaded: saving would overwrite it with this empty form. */
    val loadFailed: Boolean = false,
    val saved: Boolean = false,
    val saving: Boolean = false,
)

@HiltViewModel
class ThoughtViewModel @Inject constructor(
    private val repo: JournalRepository,
    content: ContentRepository,
    clock: Clock,
    handle: SavedStateHandle,
) : ViewModel() {
    private val existingId: String? = handle.get<String>("id")?.takeIf { it.isNotBlank() }
    // A new record's id is fixed up front so repeated saves update one record.
    private val id: String = existingId ?: java.util.UUID.randomUUID().toString()
    private var preserved: List<String> = emptyList()
    private val entryId: String? = handle.get<String>("entryId")?.takeIf { it.isNotBlank() }
    val distortionList: List<Distortion> = content.distortions
    private val known = distortionList.map { it.id }.toSet()

    private val _form = MutableStateFlow(
        ThoughtForm(date = LocalDate.now(clock.withZone(ZoneId.systemDefault())).toString(), entryId = entryId, loading = existingId != null),
    )
    val form: StateFlow<ThoughtForm> = _form.asStateFlow()
    /** What the form held when loaded (or blank), to tell whether leaving would discard edits. */
    private var baseline: ThoughtForm = _form.value

    init {
        // Load once; later DB emissions never overwrite in-progress edits.
        if (existingId != null) viewModelScope.launch {
            val r = runCatching { repo.thoughtRecord(existingId) }.getOrNull()
            _form.update { cur ->
                if (r == null) cur.copy(loading = false, loadFailed = true) else {
                    val emotions = ThoughtLogic.decodeEmotions(r.emotions)
                    val ids = ThoughtLogic.decodeIds(r.distortions)
                    preserved = ids.filter { it !in known }
                    cur.copy(
                        date = r.date, entryId = r.entryId, situation = r.situation,
                        automaticThought = r.automaticThought,
                        emotions = emotions.map { EmotionRow(it.name, it.before.toString(), it.after?.toString().orEmpty()) }
                            .ifEmpty { listOf(EmotionRow()) },
                        distortions = ids.filter { it in known }, evidenceFor = r.evidenceFor, evidenceAgainst = r.evidenceAgainst,
                        balancedThought = r.balancedThought, loading = false,
                    )
                }
            }
            baseline = _form.value
        }
    }

    fun isDirty(f: ThoughtForm): Boolean = !f.saved && !f.loading && !f.loadFailed && ThoughtLogic.isDirty(baseline, f)

    fun edit(f: (ThoughtForm) -> ThoughtForm) = _form.update(f)

    fun toggleDistortion(did: String) = edit {
        it.copy(distortions = if (did in it.distortions) it.distortions - did else it.distortions + did)
    }

    /** Null when a rating is unparseable (see [ThoughtLogic.emotions]). */
    private fun input(f: ThoughtForm): ThoughtInput? {
        val emotions = ThoughtLogic.emotions(f.emotions) ?: return null
        return ThoughtInput(
            date = f.date, entryId = f.entryId, situation = f.situation, automaticThought = f.automaticThought,
            emotions = emotions, distortions = ThoughtLogic.knownDistortions(f.distortions, known, preserved),
            evidenceFor = f.evidenceFor, evidenceAgainst = f.evidenceAgainst, balancedThought = f.balancedThought,
        )
    }

    fun canSave(f: ThoughtForm): Boolean = !ThoughtLogic.blocked(f) && input(f)?.let(ThoughtLogic::canSave) == true

    fun save() {
        val f = _form.value
        val input = input(f)?.takeIf { !ThoughtLogic.blocked(f) && ThoughtLogic.canSave(it) } ?: return
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                repo.saveThought(id, input)
                _form.update { it.copy(saved = true) }
            } catch (e: Exception) {
                _form.update { it.copy(saving = false) }
            }
        }
    }
}
