package com.ultimatejournal.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Creates old versions from the exported schemas and checks each migration keeps the data. */
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun migrate1To2KeepsHabits() {
        helper.createDatabase("migration-1-2", 1).apply {
            execSQL(
                "INSERT INTO habits (id, created_at, updated_at, deleted, dirty, device, name, kind, frequency, " +
                    "start_date, archived, sort) VALUES ('h1', 't', 't', 0, 0, 'web', 'Walk', 'boolean', 'daily', " +
                    "'2026-12-01', 0, 0)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-1-2", 2, true, JournalDatabase.MIGRATION_1_2)
        db.query("SELECT polarity, color, name FROM habits WHERE id = 'h1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("good", c.getString(0))
            assertTrue(c.isNull(1))
            assertEquals("Walk", c.getString(2))
        }
        db.close()
    }

    @Test fun createsV1AndOpensWithDatabase() {
        helper.createDatabase("migration-test", 1).close()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        androidx.room.Room.databaseBuilder(ctx, JournalDatabase::class.java, "migration-test")
            .addMigrations(JournalDatabase.MIGRATION_1_2).build().apply {
            openHelper.writableDatabase
            close()
        }
    }
}
