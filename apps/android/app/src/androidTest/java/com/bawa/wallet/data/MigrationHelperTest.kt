package com.bawa.wallet.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PRACTICES #34 (RECHECK F5): MigrationTestHelper wired.
 * Only 9.json is exported (exportSchema was off for v1..v8,
 * so no historical schema files exist for the helper to
 * arbitrate those steps — RoomMigrationHarness in the unit
 * tree is that arbitration). From v9 on, every version
 * exports its schema and this helper is the gate: creating
 * the current version and validating migrations into it
 * must pass against the checked-in schema.
 */
@RunWith(AndroidJUnit4::class)
class MigrationHelperTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun createCurrentVersionFromExportedSchema() {
        val db = helper.createDatabase(TEST_DB, 9)
        val cursor = db.query(
            "SELECT name FROM sqlite_master WHERE type='table'",
        )
        val tables = mutableSetOf<String>()
        cursor.use {
            while (it.moveToNext()) tables += it.getString(0)
        }
        assertTrue("balances missing: $tables", "balances" in tables)
        assertTrue("history_entries missing: $tables", "history_entries" in tables)
        assertTrue("contacts missing: $tables", "contacts" in tables)
        db.close()
    }

    @Test
    fun migrateCurrentToCurrentValidates() {
        helper.createDatabase(TEST_DB, 9).close()
        val db = helper.runMigrationsAndValidate(
            TEST_DB, 9, true, *ALL_MIGRATIONS,
        )
        db.close()
    }

    private companion object {
        const val TEST_DB = "migration-helper-test.db"
    }
}
