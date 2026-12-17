package com.ultimatejournal.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EntryEntity::class, HabitEntity::class, CheckinEntity::class, ThoughtRecordEntity::class,
        PromptEntity::class, SyncMetaEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun dao(): JournalDao

    companion object {
        const val NAME = "journal.db"

        /** v2: habits.polarity (default 'good') and habits.color. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE habits ADD COLUMN polarity TEXT NOT NULL DEFAULT 'good'")
                db.execSQL("ALTER TABLE habits ADD COLUMN color TEXT")
            }
        }
    }
}
