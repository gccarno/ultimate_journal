package com.ultimatejournal.app.data

import androidx.room.withTransaction
import com.ultimatejournal.app.core.Dates
import com.ultimatejournal.app.core.GridCell
import com.ultimatejournal.app.core.Habits
import com.ultimatejournal.app.core.HabitSpec
import com.ultimatejournal.app.core.Prompt
import com.ultimatejournal.app.core.Quote
import com.ultimatejournal.app.core.Quotes
import com.ultimatejournal.app.core.Rotation
import com.ultimatejournal.app.core.Slot
import com.ultimatejournal.app.core.Timestamps
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** [streak] is null for a tracking-only habit; [total7] sums the last 7 days' values. */
data class HabitRow(
    val habit: HabitEntity,
    val value: Double?,
    val streak: Int?,
    val week: Pair<Int, Int>,
    val total7: Double = 0.0,
)

/** A habit on the Habits screen: its stats as of today and the last 5 weeks of [grid]. */
data class HabitCard(val row: HabitRow, val grid: List<GridCell>)

/**
 * [entry] is the live entry (null when missing or deleted); [entryVersion] is the stored row's updated_at even when it is
 * deleted, so the Today screen can tell a newer delete from a stale query result.
 */
data class DayState(
    val entry: EntryEntity?,
    val suggestedPrompt: Prompt?,
    val habits: List<HabitRow>,
    val entryVersion: String? = entry?.updatedAt,
)

@Singleton
class JournalRepository @Inject constructor(
    private val db: JournalDatabase,
    private val content: ContentRepository,
    private val clock: Clock,
) {
    private val dao: JournalDao = db.dao()

    private val _localEdits = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits after every local write; Task 6 schedules a sync from it. */
    val localEdits: SharedFlow<Unit> = _localEdits.asSharedFlow()

    private fun now() = Timestamps.now(clock)

    private suspend fun suggest(date: String, slot: Slot): Prompt? {
        val custom = dao.activeCustomPrompts(slot.key).map { Prompt(it.id, it.text, it.slot, it.technique, builtin = false) }
        val candidates = content.prompts.filter { it.slot == slot.key } + custom
        return Rotation.pick(candidates, dao.lastUsed(slot.key).associate { it.promptId to it.lastDate }, date)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun day(date: String, slot: Slot): Flow<DayState> {
        val entryFlow = dao.entry("${date}_${slot.key}")
        val habitsFlow = dao.activeHabits().flatMapLatest { habits ->
            if (habits.isEmpty()) {
                flowOf(habits to emptyList())
            } else {
                dao.checkinsFor(habits.map { it.id }, "0000-01-01", date).map { habits to it }
            }
        }
        return combine(entryFlow, habitsFlow) { stored, (habits, checkins) ->
            val byHabit = checkins.groupBy { it.habitId }
            stored to habits.map { h -> habitRow(h, values(byHabit, h), date) }
        }.map { (stored, rows) ->
            val entry = stored?.takeIf { !it.deleted }
            DayState(entry, if (entry == null) suggest(date, slot) else null, rows, stored?.updatedAt)
        }
    }

    private fun values(byHabit: Map<String, List<CheckinEntity>>, h: HabitEntity): Map<String, Double> =
        byHabit[h.id].orEmpty().associate { it.date to it.value }

    private fun spec(h: HabitEntity) = HabitSpec(h.kind, h.target, h.frequency, h.perWeek, h.startDate, h.polarity)

    private fun habitRow(h: HabitEntity, values: Map<String, Double>, date: String): HabitRow {
        val spec = spec(h)
        return HabitRow(
            h, values[date], Habits.currentStreak(spec, values, date), Habits.weekProgress(spec, values, date),
            Habits.recentTotal(values, date),
        )
    }

    /** The Habits screen: every habit (archived ones too when asked), with stats and a 35-day grid ending [today]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun habitCards(today: String, includeArchived: Boolean): Flow<List<HabitCard>> =
        dao.habits(includeArchived).flatMapLatest { habits ->
            if (habits.isEmpty()) {
                flowOf(emptyList())
            } else {
                dao.checkinsFor(habits.map { it.id }, "0000-01-01", today).map { checkins ->
                    val byHabit = checkins.groupBy { it.habitId }
                    val gridStart = Dates.shift(today, -34)
                    habits.map { h ->
                        val values = values(byHabit, h)
                        HabitCard(habitRow(h, values, today), Habits.completionGrid(spec(h), values, gridStart, today))
                    }
                }
            }
        }

    suspend fun habit(id: String): HabitEntity? = dao.habitOnce(id)

    /** Throws IllegalArgumentException with a message for the user when [input] is invalid. */
    suspend fun createHabit(input: HabitInput, today: String): String {
        val h = WriteRules.newHabit(input, today, now()) { UUID.randomUUID().toString() }
        dao.upsert(h)
        _localEdits.tryEmit(Unit)
        return h.id
    }

    /** Throws IllegalArgumentException with a message for the user when [input] is invalid. */
    suspend fun updateHabit(id: String, input: HabitInput) = writeHabit(id) { WriteRules.editHabit(it, input, now()) }

    suspend fun setHabitArchived(id: String, archived: Boolean) =
        writeHabit(id) { WriteRules.archiveHabit(it, archived, now()) }

    suspend fun deleteHabit(id: String) = writeHabit(id) { WriteRules.deleteHabit(it, now()) }

    /** Rewrites the live habit [id] from its current row (read in the transaction); a missing one is left alone. */
    private suspend fun writeHabit(id: String, change: (HabitEntity) -> HabitEntity) {
        val wrote = db.withTransaction {
            val h = dao.habitOnce(id) ?: return@withTransaction false
            dao.upsert(change(h))
            true
        }
        if (wrote) _localEdits.tryEmit(Unit)
    }

    /**
     * [prompt] is the suggestion the UI displayed (DayState.suggestedPrompt); it is pinned only on first save or revive.
     * When [moodChanged] is false the stored mood is kept (read inside the transaction, not from UI state).
     * Returns the row as written.
     */
    suspend fun saveEntry(
        date: String,
        slot: Slot,
        mood: Int?,
        moodChanged: Boolean,
        fields: Map<String, String>,
        prompt: Prompt?,
    ): EntryEntity {
        val saved = db.withTransaction {
            val existing = dao.entryOnce("${date}_${slot.key}")
            WriteRules.entry(existing, date, slot, mood, fields, prompt, now(), moodChanged).also { dao.upsert(it) }
        }
        _localEdits.tryEmit(Unit)
        return saved
    }

    suspend fun checkIn(habitId: String, date: String, value: Double) {
        val wrote = db.withTransaction {
            val habit = dao.habitOnce(habitId) ?: return@withTransaction false
            val (checkin, moved) = WriteRules.checkin(habit, date, value, now())
            val prior = dao.checkinOnce(checkin.id) // an update keeps the original created_at
            dao.upsert(if (prior != null) checkin.copy(createdAt = prior.createdAt) else checkin)
            moved?.let { dao.upsert(it) }
            true
        }
        if (wrote) _localEdits.tryEmit(Unit)
    }

    /** Built-in prompts (read-only) for the Prompts screen. */
    val builtinPrompts: List<Prompt> get() = content.prompts

    fun customPrompts(): Flow<List<PromptEntity>> = dao.customPrompts()

    /** Throws IllegalArgumentException when [text] is blank. */
    suspend fun addPrompt(text: String, slot: Slot, technique: String) {
        dao.upsert(WriteRules.newPrompt(text, slot.key, technique, now()) { UUID.randomUUID().toString() })
        _localEdits.tryEmit(Unit)
    }

    /** Throws IllegalArgumentException when [text] is blank. Built-in prompts can't be changed (like the web). */
    suspend fun editPrompt(id: String, text: String? = null, active: Boolean? = null) =
        writePrompt(id) { WriteRules.editPrompt(it, text, active, now()) }

    suspend fun deletePrompt(id: String) = writePrompt(id) { WriteRules.deletePrompt(it, now()) }

    private suspend fun writePrompt(id: String, change: (PromptEntity) -> PromptEntity) {
        require(content.prompts.none { it.id == id }) { "Built-in prompts can't be changed" }
        val wrote = db.withTransaction {
            val p = dao.promptOnce(id) ?: return@withTransaction false
            dao.upsert(change(p))
            true
        }
        if (wrote) _localEdits.tryEmit(Unit)
    }

    /** Built-in quotes (read-only) for the Quotes screen. */
    val builtinQuotes: List<Quote> get() = content.quotes

    fun ownQuotes(): Flow<List<QuoteEntity>> = dao.ownQuotes()

    /** The quote a check-in opens with; the same one the web shows. */
    fun quote(date: String, slot: Slot): Flow<Quote?> = dao.ownQuotes().map { rows ->
        val builtin = content.quotes.filter { it.slot == slot.key }
        val own = rows.filter { it.active && (it.slot == slot.key || it.slot == "both") }
        val id = Quotes.pick(builtin.map { it.id }, own.map { Quotes.Own(it.id, it.startDate, it.createdAt) }, date)
        own.firstOrNull { it.id == id }?.let { Quote(it.id, it.slot, it.text, it.author) } ?: builtin.firstOrNull { it.id == id }
    }

    /** Throws IllegalArgumentException when the text is blank. [today] is the local date. */
    suspend fun addQuote(input: QuoteInput, today: String) {
        dao.upsert(WriteRules.newQuote(input, today, now()) { UUID.randomUUID().toString() })
        _localEdits.tryEmit(Unit)
    }

    /** Throws IllegalArgumentException when the text is blank. */
    suspend fun editQuote(id: String, input: QuoteInput? = null, active: Boolean? = null) =
        writeQuote(id) { WriteRules.editQuote(it, input, active, now()) }

    suspend fun deleteQuote(id: String) = writeQuote(id) { WriteRules.deleteQuote(it, now()) }

    private suspend fun writeQuote(id: String, change: (QuoteEntity) -> QuoteEntity) {
        val wrote = db.withTransaction {
            val q = dao.quoteOnce(id) ?: return@withTransaction false
            dao.upsert(change(q))
            true
        }
        if (wrote) _localEdits.tryEmit(Unit)
    }

    suspend fun thoughtRecord(id: String): ThoughtRecordEntity? = dao.thoughtRecord(id)?.takeIf { !it.deleted }

    suspend fun saveThought(id: String?, input: ThoughtInput): String {
        val existing = id?.let { dao.thoughtRecord(it) }
        val record = WriteRules.thoughtRecord(existing, input, now()) { UUID.randomUUID().toString() }
        dao.upsert(record)
        _localEdits.tryEmit(Unit)
        return record.id
    }

    fun recentThoughts(today: String): Flow<List<ThoughtRecordEntity>> =
        dao.thoughtRecordsSince(Dates.shift(today, -30))

    fun worksheetsBetween(from: String, to: String): Flow<List<WorksheetEntity>> = dao.worksheetsBetween(from, to)

    suspend fun worksheet(id: String): WorksheetEntity? = dao.worksheet(id)?.takeIf { !it.deleted }

    /** [entryId] is the check-in a new worksheet was opened from; an existing one keeps its own. */
    suspend fun saveWorksheet(id: String, templateId: String, date: String, answers: String, entryId: String?) {
        db.withTransaction { dao.upsert(WriteRules.worksheet(dao.worksheet(id), id, templateId, date, answers, now(), entryId)) }
        _localEdits.tryEmit(Unit)
    }

    suspend fun deleteWorksheet(id: String) {
        val wrote = db.withTransaction {
            val w = dao.worksheet(id)?.takeIf { !it.deleted } ?: return@withTransaction false
            dao.upsert(WriteRules.deleteWorksheet(w, now()))
            true
        }
        if (wrote) _localEdits.tryEmit(Unit)
    }

    fun entriesBetween(from: String, to: String): Flow<List<EntryEntity>> = dao.entriesBetween(from, to)

    fun thoughtsBetween(from: String, to: String): Flow<List<ThoughtRecordEntity>> = dao.thoughtRecordsBetween(from, to)
}
