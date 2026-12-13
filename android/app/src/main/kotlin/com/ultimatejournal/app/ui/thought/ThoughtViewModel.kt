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

/** Emotion ratings are kept as text while editing so partial input survives. */
data class EmotionRow(val name: String = "", val before: String = "", val after: String = "")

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
    val saved: Boolean = false,
)

@HiltViewModel
class ThoughtViewModel @Inject constructor(
    private val repo: JournalRepository,
    content: ContentRepository,
    clock: Clock,
    handle: SavedStateHandle,
) : ViewModel() {
    private val id: String? = handle.get<String>("id")?.takeIf { it.isNotBlank() }
    private val entryId: String? = handle.get<String>("entryId")?.takeIf { it.isNotBlank() }
    val distortionList: List<Distortion> = content.distortions
    private val known = distortionList.map { it.id }.toSet()

    private val _form = MutableStateFlow(
        ThoughtForm(date = LocalDate.now(clock.withZone(ZoneId.systemDefault())).toString(), entryId = entryId, loading = id != null),
    )
    val form: StateFlow<ThoughtForm> = _form.asStateFlow()

    init {
        // Load once; later DB emissions never overwrite in-progress edits.
        if (id != null) viewModelScope.launch {
            val r = repo.thoughtRecord(id)
            _form.update { cur ->
                if (r == null) cur.copy(loading = false) else {
                    val emotions = Json.decodeFromString<List<Emotion>>(r.emotions)
                    val ids = Json.decodeFromString(ListSerializer(String.serializer()), r.distortions)
                    cur.copy(
                        date = r.date, entryId = r.entryId, situation = r.situation,
                        automaticThought = r.automaticThought,
                        emotions = emotions.map { EmotionRow(it.name, it.before.toString(), it.after?.toString().orEmpty()) }
                            .ifEmpty { listOf(EmotionRow()) },
                        distortions = ids, evidenceFor = r.evidenceFor, evidenceAgainst = r.evidenceAgainst,
                        balancedThought = r.balancedThought, loading = false,
                    )
                }
            }
        }
    }

    fun edit(f: (ThoughtForm) -> ThoughtForm) = _form.update(f)

    fun toggleDistortion(did: String) = edit {
        it.copy(distortions = if (did in it.distortions) it.distortions - did else it.distortions + did)
    }

    /** Null when a rating is unparseable (blank "before" is invalid; blank "after" is none). */
    private fun input(f: ThoughtForm): ThoughtInput? {
        val rows = f.emotions.filter { it.name.isNotBlank() || it.before.isNotBlank() || it.after.isNotBlank() }
        val emotions = rows.map { r ->
            val before = ThoughtLogic.clampRating(r.before) ?: return null
            val after = if (r.after.isBlank()) null else (ThoughtLogic.clampRating(r.after) ?: return null)
            Emotion(r.name.trim(), before, after)
        }
        return ThoughtInput(
            date = f.date, entryId = f.entryId, situation = f.situation, automaticThought = f.automaticThought,
            emotions = emotions, distortions = ThoughtLogic.knownDistortions(f.distortions, known),
            evidenceFor = f.evidenceFor, evidenceAgainst = f.evidenceAgainst, balancedThought = f.balancedThought,
        )
    }

    fun canSave(f: ThoughtForm): Boolean = !f.loading && input(f)?.let(ThoughtLogic::canSave) == true

    fun save() {
        val f = _form.value
        val input = input(f)?.takeIf { !f.loading && ThoughtLogic.canSave(it) } ?: return
        viewModelScope.launch {
            repo.saveThought(id, input)
            _form.update { it.copy(saved = true) }
        }
    }
}
