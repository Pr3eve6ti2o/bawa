package com.bawa.wallet.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * UI2-7 (AUD-050): the v8 -> v9 migration makes
 * history_entries.timestampMillis nullable. A genuine v8 file
 * (all v8 DDL verbatim from Migrations.kt) carrying one dated
 * row and one row the old parse fallback stamped 0 opens under
 * the production builder: Room validates the v9 schema itself,
 * the dated row keeps its timestamp, and the 0 row — a
 * fabricated date, since no supported chain has a transaction
 * at epoch 0 — comes back NULL, the honest unknown.
 */
@RunWith(RobolectricTestRunner::class)
class HistoryTimestampMigrationTest {

    private val dbName = "history-timestamp-migration-test.db"

    private val v8Ddl = listOf(
        "CREATE TABLE IF NOT EXISTS `balances` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `tokenContract` TEXT NOT NULL, `symbol` TEXT NOT NULL, `decimals` INTEGER NOT NULL, `balanceRaw` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `account`, `tokenContract`))",
        "CREATE TABLE IF NOT EXISTS `custom_tokens` (`chainId` INTEGER NOT NULL, `contract` TEXT NOT NULL, `symbol` TEXT NOT NULL, `name` TEXT NOT NULL, `decimals` INTEGER NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `contract`))",
        "CREATE TABLE IF NOT EXISTS `history_entries` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `entryKey` TEXT NOT NULL, `hash` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, `fromAddr` TEXT NOT NULL, `toAddr` TEXT, `valueRaw` TEXT NOT NULL, `feeWei` TEXT, `status` TEXT NOT NULL, `method` TEXT, `kind` TEXT NOT NULL, `tokenContract` TEXT, `tokenSymbol` TEXT, `tokenDecimals` INTEGER, PRIMARY KEY(`chainId`, `account`, `entryKey`))",
        "CREATE TABLE IF NOT EXISTS `prices` (`chainId` INTEGER NOT NULL, `contract` TEXT NOT NULL, `usdPrice` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `contract`))",
        "CREATE TABLE IF NOT EXISTS `portfolio_snapshots` (`account` TEXT NOT NULL, `accountIndex` INTEGER NOT NULL, `timestampMillis` INTEGER NOT NULL, `totalUsd` TEXT NOT NULL, PRIMARY KEY(`account`, `timestampMillis`))",
        "CREATE TABLE IF NOT EXISTS `tx_notes` (`account` TEXT NOT NULL, `chainId` INTEGER NOT NULL, `txHash` TEXT NOT NULL, `note` TEXT NOT NULL, `category` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`account`, `chainId`, `txHash`))",
        "CREATE TABLE IF NOT EXISTS `contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `note` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `contact_addresses` (`contactId` INTEGER NOT NULL, `address` TEXT NOT NULL, `chainId` INTEGER, PRIMARY KEY(`contactId`, `address`))",
        "CREATE TABLE IF NOT EXISTS `accounting_events` (`account` TEXT NOT NULL, `family` TEXT NOT NULL, `chainId` INTEGER NOT NULL, `txHash` TEXT NOT NULL, `legIndex` INTEGER NOT NULL, `timestampMillis` INTEGER NOT NULL, `kind` TEXT NOT NULL, `assetKey` TEXT NOT NULL, `amountRaw` TEXT NOT NULL, `unitPriceUsd` TEXT, `priceTier` TEXT NOT NULL, `provenance` TEXT NOT NULL, `feeAssetKey` TEXT, `feeAmountRaw` TEXT, `feeUsd` TEXT, PRIMARY KEY(`account`, `chainId`, `txHash`, `legIndex`, `kind`))",
        "CREATE TABLE IF NOT EXISTS `cost_lots` (`account` TEXT NOT NULL, `assetKey` TEXT NOT NULL, `acquiredEventKey` TEXT NOT NULL, `acquiredAtMillis` INTEGER NOT NULL, `amountRaw` TEXT NOT NULL, `unitCostUsd` TEXT, `priceTier` TEXT NOT NULL, PRIMARY KEY(`account`, `assetKey`, `acquiredEventKey`))",
        "CREATE TABLE IF NOT EXISTS `cost_matches` (`account` TEXT NOT NULL, `assetKey` TEXT NOT NULL, `disposalEventKey` TEXT NOT NULL, `lotEventKey` TEXT NOT NULL, `amountRaw` TEXT NOT NULL, `realisedGainUsd` TEXT, PRIMARY KEY(`account`, `assetKey`, `disposalEventKey`, `lotEventKey`))",
    )

    @Test
    fun v8HistoryRowsMigrateDatedKeptAndEpochZeroBecomesNull() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // 1. A real v8 database: one dated history row and one
        //    row carrying the old fallback's 0.
        //    (F5/DL-219: shared RoomMigrationHarness scaffold).
        RoomMigrationHarness.createLegacy(context, dbName, 8, v8Ddl) { raw ->
            raw.execSQL(
                "INSERT INTO history_entries VALUES (1, '0xabc', '0xdated', '0xdated', 1700000000000, " +
                    "'0x1111111111111111111111111111111111111111', '0xabc', '1000', NULL, 'ok', NULL, 'TX', NULL, NULL, NULL)",
            )
            raw.execSQL(
                "INSERT INTO history_entries VALUES (1, '0xabc', '0xundated', '0xundated', 0, " +
                    "'0x2222222222222222222222222222222222222222', '0xabc', '2000', NULL, 'ok', NULL, 'TX', NULL, NULL, NULL)",
            )
        }

        // 2. Open with the production builder: MIGRATION_8_9
        //    runs and Room validates the v9 schema itself.
        val db = RoomMigrationHarness.openProduction(context, dbName)

        runBlocking {
            val rows = db.historyDao().forAccount(1, "0xabc")
            assertEquals(2, rows.size)
            val byHash = rows.associateBy { it.hash }
            // The dated row is untouched, to the millisecond.
            assertEquals(1_700_000_000_000L, byHash["0xdated"]!!.timestampMillis)
            assertEquals("1000", byHash["0xdated"]!!.valueRaw)
            // The fabricated epoch is now the honest unknown.
            assertNull(byHash["0xundated"]!!.timestampMillis)
            assertEquals("2000", byHash["0xundated"]!!.valueRaw)

            // The v9 column round-trips both shapes.
            db.historyDao().upsertAll(
                listOf(
                    HistoryEntity(
                        chainId = 1, account = "0xabc", entryKey = "0xnew", hash = "0xnew",
                        timestampMillis = null, fromAddr = "0x3333333333333333333333333333333333333333",
                        toAddr = "0xabc", valueRaw = "3000", feeWei = null, status = "ok",
                        method = null, kind = "TX", tokenContract = null,
                        tokenSymbol = null, tokenDecimals = null,
                    ),
                ),
            )
            val after = db.historyDao().forAccount(1, "0xabc").associateBy { it.hash }
            assertEquals(3, after.size)
            assertNull(after["0xnew"]!!.timestampMillis)
        }
        db.close()
        context.deleteDatabase(dbName)
    }
}
