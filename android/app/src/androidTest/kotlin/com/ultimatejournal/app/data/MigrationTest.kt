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

    @Test fun migrate2To3AddsWorksheetsAndKeepsEntries() {
        helper.createDatabase("migration-2-3", 2).apply {
            execSQL(
                "INSERT INTO entries (id, created_at, updated_at, deleted, dirty, device, date, slot, fields) VALUES " +
                    "('2026-12-09_morning', 't', 't', 0, 1, 'android', '2026-12-09', 'morning', '{\"answer\":\"x\"}')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-2-3", 3, true, JournalDatabase.MIGRATION_2_3)
        db.query("SELECT fields, dirty FROM entries").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("{\"answer\":\"x\"}", c.getString(0))
            assertEquals(1, c.getInt(1))
        }
        db.query("SELECT COUNT(*) FROM worksheets").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        db.close()
    }

    @Test fun migrate3To4AddsQuotesAndKeepsWorksheets() {
        helper.createDatabase("migration-3-4", 3).apply {
            execSQL(
                "INSERT INTO worksheets (id, created_at, updated_at, deleted, dirty, device, date, template_id, answers) " +
                    "VALUES ('w1', 't', 't', 0, 0, 'web', '2026-12-25', 'one_small_step', '{}')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-3-4", 4, true, JournalDatabase.MIGRATION_3_4)
        db.query("SELECT COUNT(*) FROM worksheets").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.query("SELECT COUNT(*) FROM quotes").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        db.close()
    }

    @Test fun createsV1AndOpensWithDatabase() {
        helper.createDatabase("migration-test", 1).close()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        androidx.room.Room.databaseBuilder(ctx, JournalDatabase::class.java, "migration-test")
            .addMigrations(*JournalDatabase.MIGRATIONS).build().apply {
            openHelper.writableDatabase
            close()
        }
    }
}
