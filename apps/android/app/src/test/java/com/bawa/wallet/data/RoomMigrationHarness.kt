package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory

/**
 * F5 (DL-219 Room-harness leg + PRACTICES #4/#34): the ONE shared
 * migration-test scaffold. Before this, MigrationTest,
 * ContactsMigrationTest and HistoryTimestampMigrationTest each
 * re-implemented the same create-legacy-file / open-with-
 * production-builder dance. [createLegacy] builds a genuine
 * old-version database file (raw helper, DDL verbatim from the
 * era, seeded by the caller, never upgraded by the helper);
 * [openProduction] opens it with the production Room builder +
 * ALL_MIGRATIONS so Room's own upgrade path and schema
 * validation run. Note on PRACTICES #34: MigrationTestHelper
 * needs exported schemas for every historical version; only
 * 9.json exists (exportSchema was off before), so the helper
 * cannot arbitrate 1->9 — this harness is the equivalent
 * arbitration for the versions that predate schema export, and
 * future versions export their schema for the helper.
 */
object RoomMigrationHarness {

    fun createLegacy(
        context: Context,
        dbName: String,
        version: Int,
        ddl: List<String>,
        seed: (SupportSQLiteDatabase) -> Unit,
    ) {
        context.deleteDatabase(dbName)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    ddl.forEach { db.execSQL(it) }
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = throw IllegalStateException(
                    "v$version helper must never upgrade",
                )
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        seed(helper.writableDatabase)
        helper.close()
    }

    fun openProduction(context: Context, dbName: String): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*ALL_MIGRATIONS)
            .build()
}
