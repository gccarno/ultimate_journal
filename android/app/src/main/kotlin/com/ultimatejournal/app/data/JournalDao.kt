package com.ultimatejournal.app.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class PromptUse(
    @ColumnInfo(name = "prompt_id") val promptId: String,
    @ColumnInfo(name = "last_date") val lastDate: String,
)

@Dao
interface JournalDao {
    @Query("SELECT * FROM entries WHERE id = :id")
    fun entry(id: String): Flow<EntryEntity?>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun entryOnce(id: String): EntryEntity?

    @Query("SELECT * FROM habits WHERE deleted = 0 AND archived = 0 ORDER BY sort, created_at")
    fun activeHabits(): Flow<List<HabitEntity>>

    /** Every habit for the Habits screen, ordered like the web (`sort, name`). */
    @Query("SELECT * FROM habits WHERE deleted = 0 AND (:includeArchived OR archived = 0) ORDER BY sort, name")
    fun habits(includeArchived: Boolean): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE id = :id AND deleted = 0")
    suspend fun habitOnce(id: String): HabitEntity?

    @Query(
        "SELECT * FROM checkins WHERE deleted = 0 AND habit_id IN (:habitIds) AND date BETWEEN :from AND :to",
    )
    fun checkinsFor(habitIds: List<String>, from: String, to: String): Flow<List<CheckinEntity>>

    @Query("SELECT * FROM checkins WHERE id = :id")
    suspend fun checkinOnce(id: String): CheckinEntity?

    @Query("SELECT * FROM thought_records WHERE deleted = 0 AND date >= :date ORDER BY date DESC, created_at DESC")
    fun thoughtRecordsSince(date: String): Flow<List<ThoughtRecordEntity>>

    @Query("SELECT * FROM thought_records WHERE deleted = 0 AND date BETWEEN :from AND :to ORDER BY date, created_at")
    fun thoughtRecordsBetween(from: String, to: String): Flow<List<ThoughtRecordEntity>>

    @Query("SELECT * FROM entries WHERE deleted = 0 AND date BETWEEN :from AND :to ORDER BY date, slot")
    fun entriesBetween(from: String, to: String): Flow<List<EntryEntity>>

    @Query("SELECT * FROM thought_records WHERE id = :id")
    suspend fun thoughtRecord(id: String): ThoughtRecordEntity?

    @Query("SELECT * FROM worksheets WHERE deleted = 0 AND date BETWEEN :from AND :to ORDER BY date, created_at")
    fun worksheetsBetween(from: String, to: String): Flow<List<WorksheetEntity>>

    @Query("SELECT * FROM worksheets WHERE id = :id")
    suspend fun worksheet(id: String): WorksheetEntity?

    /** The Prompts screen's own prompts, oldest first (both slots, paused ones too). */
    @Query("SELECT * FROM prompts WHERE deleted = 0 ORDER BY created_at, id")
    fun customPrompts(): Flow<List<PromptEntity>>

    @Query("SELECT * FROM prompts WHERE id = :id AND deleted = 0")
    suspend fun promptOnce(id: String): PromptEntity?

    @Query("SELECT * FROM prompts WHERE deleted = 0 AND active = 1 AND slot = :slot")
    suspend fun activeCustomPrompts(slot: String): List<PromptEntity>

    /** The user's own quotes, oldest first (paused ones too). */
    @Query("SELECT * FROM quotes WHERE deleted = 0 ORDER BY created_at, id")
    fun ownQuotes(): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE id = :id AND deleted = 0")
    suspend fun quoteOnce(id: String): QuoteEntity?

    @Query(
        "SELECT prompt_id, MAX(date) AS last_date FROM entries " +
            "WHERE slot = :slot AND deleted = 0 AND prompt_id IS NOT NULL GROUP BY prompt_id",
    )
    suspend fun lastUsed(slot: String): List<PromptUse>

    @Query(
        "SELECT (SELECT COUNT(*) FROM entries WHERE dirty = 1) + (SELECT COUNT(*) FROM habits WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM checkins WHERE dirty = 1) + (SELECT COUNT(*) FROM thought_records WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM prompts WHERE dirty = 1) + (SELECT COUNT(*) FROM worksheets WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM quotes WHERE dirty = 1)",
    )
    fun pendingCount(): Flow<Int>

    @Query(
        "SELECT (SELECT COUNT(*) FROM entries WHERE dirty = 1) + (SELECT COUNT(*) FROM habits WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM checkins WHERE dirty = 1) + (SELECT COUNT(*) FROM thought_records WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM prompts WHERE dirty = 1) + (SELECT COUNT(*) FROM worksheets WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM quotes WHERE dirty = 1)",
    )
    suspend fun pendingCountOnce(): Int

    @Upsert suspend fun upsert(entry: EntryEntity)

    @Upsert suspend fun upsert(habit: HabitEntity)

    @Upsert suspend fun upsert(checkin: CheckinEntity)

    @Upsert suspend fun upsert(record: ThoughtRecordEntity)

    @Upsert suspend fun upsert(prompt: PromptEntity)

    @Upsert suspend fun upsert(worksheet: WorksheetEntity)

    @Upsert suspend fun upsert(quote: QuoteEntity)
}
