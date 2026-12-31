package com.ultimatejournal.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Table and column names mirror backend/app/core/db.py exactly; the sync engine moves rows as column-keyed maps.

@Entity(tableName = "entries", indices = [Index("date", name = "entries_date")])
data class EntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    val date: String,
    val slot: String,
    val mood: Int?,
    @ColumnInfo(name = "prompt_id") val promptId: String?,
    @ColumnInfo(name = "prompt_text") val promptText: String?,
    /** JSON object of strings. */
    val fields: String,
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    val name: String,
    val kind: String,
    val unit: String?,
    val target: Double?,
    val frequency: String,
    @ColumnInfo(name = "per_week") val perWeek: Int?,
    @ColumnInfo(name = "start_date") val startDate: String,
    val archived: Boolean,
    val sort: Int,
    /** "good" or "bad" (a tick is a slip, a numeric target is a limit). Added in schema v2. */
    @ColumnInfo(defaultValue = "good") val polarity: String = "good",
    /** Swatch name, or null for the polarity default. Added in schema v2. */
    val color: String? = null,
)

@Entity(tableName = "checkins", indices = [Index("habit_id", "date", name = "checkins_habit_date")])
data class CheckinEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    @ColumnInfo(name = "habit_id") val habitId: String,
    val date: String,
    val value: Double,
)

@Entity(tableName = "thought_records", indices = [Index("date", name = "thought_records_date")])
data class ThoughtRecordEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    @ColumnInfo(name = "entry_id") val entryId: String?,
    val date: String,
    val situation: String,
    @ColumnInfo(name = "automatic_thought") val automaticThought: String,
    /** JSON [{name, before, after}]. */
    val emotions: String,
    /** JSON array of distortion ids. */
    val distortions: String,
    @ColumnInfo(name = "evidence_for") val evidenceFor: String,
    @ColumnInfo(name = "evidence_against") val evidenceAgainst: String,
    @ColumnInfo(name = "balanced_thought") val balancedThought: String,
)

@Entity(tableName = "prompts")
data class PromptEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    val text: String,
    val slot: String,
    val technique: String,
    val active: Boolean,
)

/** A filled-in CBT worksheet. Added in schema v3. */
@Entity(tableName = "worksheets", indices = [Index("date", name = "worksheets_date")])
data class WorksheetEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    @ColumnInfo(name = "entry_id") val entryId: String?,
    val date: String,
    /** May be a worksheet this version doesn't know. */
    @ColumnInfo(name = "template_id") val templateId: String,
    /** JSON object keyed by template field id. */
    val answers: String,
)

/** One of the user's own quotes. Added in schema v4. */
@Entity(tableName = "quotes")
data class QuoteEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    val deleted: Boolean,
    val dirty: Boolean,
    val device: String,
    val text: String,
    /** May be empty. */
    val author: String,
    /** "morning", "evening" or "both". */
    val slot: String,
    val active: Boolean,
    /** The local date it was added. */
    @ColumnInfo(name = "start_date") val startDate: String,
)

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val key: String,
    val value: String?,
)
