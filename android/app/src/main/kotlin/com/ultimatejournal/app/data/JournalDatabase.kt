package com.ultimatejournal.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        EntryEntity::class, HabitEntity::class, CheckinEntity::class, ThoughtRecordEntity::class,
        PromptEntity::class, SyncMetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun dao(): JournalDao

    companion object {
        const val NAME = "journal.db"
    }
}
