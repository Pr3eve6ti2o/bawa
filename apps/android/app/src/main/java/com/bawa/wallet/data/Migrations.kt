package com.bawa.wallet.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Real migrations for every schema version this app has ever produced
 * (B12: replaces the pre-release fallbackToDestructiveMigration, which
 * would have silently wiped balances/history/address book on upgrade).
 *
 * The CREATE TABLE statements are copied verbatim from Room's generated
 * AppDatabase_Impl for the target version, so a migrated database is
 * byte-identical in schema to a freshly created one.
 *
 * History: v1 (B05) balances only -> v2 (B08) + custom_tokens ->
 * v3 (B10) + history_entries, prices -> v4 (B11) + address_book ->
 * v5 (U8) + portfolio_snapshots -> v6 (U11) + tx_notes ->
 * v7 (G28) address_book replaced by contacts + contact_addresses
 * (rows carried over by [MIGRATION_6_7], grouped by name — the
 * contact model's one-or-more-addresses shape; nothing dropped) ->
 * v8 (G30) + accounting_events (append-only journal) and the
 * derived cost_lots / cost_matches tables (pure additions — no
 * existing table changes shape, nothing is carried or dropped).
 * v9 (UI2-7 / AUD-050): history_entries.timestampMillis becomes
 * nullable (table rebuilt by [MIGRATION_8_9], rows carried over;
 * stored 0s — which only the old parse fallback could write —
 * become NULL, the honest unknown).
 * The balances table itself never changed shape.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_tokens` (`chainId` INTEGER NOT NULL, `contract` TEXT NOT NULL, `symbol` TEXT NOT NULL, `name` TEXT NOT NULL, `decimals` INTEGER NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `contract`))",
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `history_entries` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `entryKey` TEXT NOT NULL, `hash` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, `fromAddr` TEXT NOT NULL, `toAddr` TEXT, `valueRaw` TEXT NOT NULL, `feeWei` TEXT, `status` TEXT NOT NULL, `method` TEXT, `kind` TEXT NOT NULL, `tokenContract` TEXT, `tokenSymbol` TEXT, `tokenDecimals` INTEGER, PRIMARY KEY(`chainId`, `account`, `entryKey`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `prices` (`chainId` INTEGER NOT NULL, `contract` TEXT NOT NULL, `usdPrice` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `contract`))",
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `address_book` (`address` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`address`))",
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `portfolio_snapshots` (`account` TEXT NOT NULL, `accountIndex` INTEGER NOT NULL, `timestampMillis` INTEGER NOT NULL, `totalUsd` TEXT NOT NULL, PRIMARY KEY(`account`, `timestampMillis`))",
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `tx_notes` (`account` TEXT NOT NULL, `chainId` INTEGER NOT NULL, `txHash` TEXT NOT NULL, `note` TEXT NOT NULL, `category` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`account`, `chainId`, `txHash`))",
        )
    }
}

/**
 * G28: the address book becomes contacts. The new tables are
 * created, every legacy row is carried over through the pure
 * shaping ([ContactShaping.shapeLegacyBook] — the same function
 * the JVM tests pin), and only then is the legacy table
 * dropped. createdAtMillis is 0 for migrated contacts: the
 * legacy book never recorded one, and inventing a date would
 * be a fabricated fact.
 */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `note` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `contact_addresses` (`contactId` INTEGER NOT NULL, `address` TEXT NOT NULL, `chainId` INTEGER, PRIMARY KEY(`contactId`, `address`))",
        )
        val legacy = mutableListOf<AddressBookEntity>()
        db.query("SELECT `address`, `name` FROM `address_book`").use { cursor ->
            val addressIdx = cursor.getColumnIndexOrThrow("address")
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                legacy.add(AddressBookEntity(cursor.getString(addressIdx), cursor.getString(nameIdx)))
            }
        }
        for (draft in ContactShaping.shapeLegacyBook(legacy)) {
            val values = ContentValues().apply {
                put("name", draft.name)
                put("note", "")
                put("createdAtMillis", 0L)
            }
            val contactId = db.insert("contacts", SQLiteDatabase.CONFLICT_NONE, values)
            // AUD-045: a failed insert returns -1 and the loop
            // below would have written every address as an
            // orphan under contactId -1. Abort instead — Room
            // runs migrations in a transaction, so the upgrade
            // rolls back whole rather than half-migrating.
            check(contactId != -1L) { "MIGRATION_6_7: could not insert contact '${draft.name}'" }
            for (address in draft.addresses) {
                db.execSQL(
                    "INSERT INTO `contact_addresses` (`contactId`, `address`, `chainId`) VALUES (?, ?, NULL)",
                    arrayOf(contactId, address),
                )
            }
        }
        db.execSQL("DROP TABLE IF EXISTS `address_book`")
    }
}

/**
 * G30: cost basis storage. Three new tables, all pure additions:
 * the append-only accounting_events journal and the derived
 * cost_lots / cost_matches (wiped and rebuilt per pool by the
 * FIFO engine — they hold no user data of their own).
 */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `accounting_events` (`account` TEXT NOT NULL, `family` TEXT NOT NULL, `chainId` INTEGER NOT NULL, `txHash` TEXT NOT NULL, `legIndex` INTEGER NOT NULL, `timestampMillis` INTEGER NOT NULL, `kind` TEXT NOT NULL, `assetKey` TEXT NOT NULL, `amountRaw` TEXT NOT NULL, `unitPriceUsd` TEXT, `priceTier` TEXT NOT NULL, `provenance` TEXT NOT NULL, `feeAssetKey` TEXT, `feeAmountRaw` TEXT, `feeUsd` TEXT, PRIMARY KEY(`account`, `chainId`, `txHash`, `legIndex`, `kind`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `cost_lots` (`account` TEXT NOT NULL, `assetKey` TEXT NOT NULL, `acquiredEventKey` TEXT NOT NULL, `acquiredAtMillis` INTEGER NOT NULL, `amountRaw` TEXT NOT NULL, `unitCostUsd` TEXT, `priceTier` TEXT NOT NULL, PRIMARY KEY(`account`, `assetKey`, `acquiredEventKey`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `cost_matches` (`account` TEXT NOT NULL, `assetKey` TEXT NOT NULL, `disposalEventKey` TEXT NOT NULL, `lotEventKey` TEXT NOT NULL, `amountRaw` TEXT NOT NULL, `realisedGainUsd` TEXT, PRIMARY KEY(`account`, `assetKey`, `disposalEventKey`, `lotEventKey`))",
        )
    }
}

/**
 * UI2-7 (AUD-050): history_entries.timestampMillis becomes
 * nullable so an item whose source gave no usable timestamp can
 * be stored as UNKNOWN instead of epoch 0. SQLite cannot drop a
 * NOT NULL in place, so the table is rebuilt with Room's v9
 * shape and every row carried over. A stored 0 becomes NULL: the
 * only writer of 0 was parseTimestamp's old fallback — no chain
 * this app supports has a transaction at epoch 0 (every one
 * launched in 2015 or later), so a stored 0 is a fabricated date
 * being reclassified as the unknown it always was, never a real
 * timestamp being erased.
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `history_entries_new` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `entryKey` TEXT NOT NULL, `hash` TEXT NOT NULL, `timestampMillis` INTEGER, `fromAddr` TEXT NOT NULL, `toAddr` TEXT, `valueRaw` TEXT NOT NULL, `feeWei` TEXT, `status` TEXT NOT NULL, `method` TEXT, `kind` TEXT NOT NULL, `tokenContract` TEXT, `tokenSymbol` TEXT, `tokenDecimals` INTEGER, PRIMARY KEY(`chainId`, `account`, `entryKey`))",
        )
        db.execSQL(
            "INSERT INTO `history_entries_new` (`chainId`, `account`, `entryKey`, `hash`, `timestampMillis`, `fromAddr`, `toAddr`, `valueRaw`, `feeWei`, `status`, `method`, `kind`, `tokenContract`, `tokenSymbol`, `tokenDecimals`) " +
                "SELECT `chainId`, `account`, `entryKey`, `hash`, CASE WHEN `timestampMillis` = 0 THEN NULL ELSE `timestampMillis` END, `fromAddr`, `toAddr`, `valueRaw`, `feeWei`, `status`, `method`, `kind`, `tokenContract`, `tokenSymbol`, `tokenDecimals` FROM `history_entries`",
        )
        db.execSQL("DROP TABLE IF EXISTS `history_entries`")
        db.execSQL("ALTER TABLE `history_entries_new` RENAME TO `history_entries`")
    }
}

val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
