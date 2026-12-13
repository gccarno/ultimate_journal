package com.ultimatejournal.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

/** Harness for future schema versions: creates v1 from the exported schema and opens it with the real database class. */
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JournalDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test fun createsV1AndOpensWithDatabase() {
        helper.createDatabase("migration-test", 1).close()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        androidx.room.Room.databaseBuilder(ctx, JournalDatabase::class.java, "migration-test").build().apply {
            openHelper.writableDatabase
            close()
        }
    }
}
