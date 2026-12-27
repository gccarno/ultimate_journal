package com.ultimatejournal.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EntryEntity::class, HabitEntity::class, CheckinEntity::class, ThoughtRecordEntity::class,
        PromptEntity::class, WorksheetEntity::class, QuoteEntity::class, SyncMetaEntity::class,
    ],
    version = 4,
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

        /** v3: the worksheets table. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `worksheets` (`id` TEXT NOT NULL, `created_at` TEXT NOT NULL, " +
                        "`updated_at` TEXT NOT NULL, `deleted` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, " +
                        "`device` TEXT NOT NULL, `entry_id` TEXT, `date` TEXT NOT NULL, `template_id` TEXT NOT NULL, " +
                        "`answers` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `worksheets_date` ON `worksheets` (`date`)")
            }
        }

        /** v4: the user's own quotes. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `quotes` (`id` TEXT NOT NULL, `created_at` TEXT NOT NULL, " +
                        "`updated_at` TEXT NOT NULL, `deleted` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, " +
                        "`device` TEXT NOT NULL, `text` TEXT NOT NULL, `author` TEXT NOT NULL, `slot` TEXT NOT NULL, " +
                        "`active` INTEGER NOT NULL, `start_date` TEXT NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}
