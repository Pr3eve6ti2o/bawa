package com.bawa.wallet.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * B12: the v1 -> v8 migration chain must create every later table with
 * exactly Room's current schema and must preserve existing rows (the
 * whole point of replacing destructive fallback). Strategy: create a
 * genuine v1 database file with a raw open helper (balances only, one
 * row), then open it with the production Room builder + ALL_MIGRATIONS
 * and let Room's own upgrade path (including its schema validation)
 * run. (U8 extended the chain to v5: portfolio_snapshots; U11 to v6:
 * tx_notes; G28 to v7: the address book becomes contacts — with an
 * empty book here, the data-carrying case is ContactsMigrationTest's;
 * G30 to v8: the accounting tables.)
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val dbName = "migration-test.db"

    private val v1BalancesDdl =
        "CREATE TABLE IF NOT EXISTS `balances` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `tokenContract` TEXT NOT NULL, `symbol` TEXT NOT NULL, `decimals` INTEGER NOT NULL, `balanceRaw` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `account`, `tokenContract`))"

    @Test
    fun v1ToV8PreservesRowsAndPassesRoomValidation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // 1. A real v1 database file: balances only, one row, version 1
        //    (F5/DL-219: shared RoomMigrationHarness scaffold).
        RoomMigrationHarness.createLegacy(context, dbName, 1, listOf(v1BalancesDdl)) { raw ->
            raw.execSQL(
                "INSERT INTO balances VALUES (1, '0xabc', '', 'ETH', 18, '1000000000000000000', 42)",
            )
        }

        // 2. Open with the production builder: migrations 1->2->...->8
        //    run, and Room validates the resulting schema itself.
        val db = RoomMigrationHarness.openProduction(context, dbName)

        runBlocking {
            val rows = db.balanceDao().forAccount("0xabc")
            assertEquals(1, rows.size)
            assertEquals("ETH", rows[0].symbol)
            assertEquals("1000000000000000000", rows[0].balanceRaw)

            // Every later table exists and is usable.
            assertTrue(db.customTokenDao().all().isEmpty())
            assertTrue(db.historyDao().forAccount(1, "0xabc").isEmpty())
            assertTrue(db.priceDao().forChain(1).isEmpty())
            // G28: the contacts tables exist and round-trip (the
            // book this v1 wallet migrates is empty; the
            // rows-carrying case is ContactsMigrationTest's).
            assertTrue(db.contactDao().allContacts().isEmpty())
            val contactId = db.contactDao().insertContact(
                ContactEntity(name = "Test", note = "", createdAtMillis = 42),
            )
            db.contactDao().upsertAddress(ContactAddressEntity(contactId, "0xdef", null))
            assertEquals("Test", db.contactDao().allContacts()[0].name)
            assertEquals("0xdef", db.contactDao().allAddresses()[0].address)
            // U8: the v5 snapshots table exists and round-trips.
            assertTrue(db.portfolioSnapshotDao().forAccount("0xabc").isEmpty())
            db.portfolioSnapshotDao().insert(
                PortfolioSnapshotEntity("0xabc", 0, 42L, "123.45"),
            )
            assertEquals("123.45", db.portfolioSnapshotDao().forAccount("0xabc")[0].totalUsd)
            // U11: the v6 notes table exists and round-trips.
            assertTrue(db.txNoteDao().forAccount("0xabc").isEmpty())
            db.txNoteDao().upsert(
                TxNoteEntity("0xabc", 1, "0xhash", "Rent money", "Income", 42),
            )
            val notes = db.txNoteDao().forAccount("0xabc")
            assertEquals(1, notes.size)
            assertEquals("Rent money", notes[0].note)
            assertEquals("Income", notes[0].category)
            // G30: the v8 accounting tables exist and round-trip —
            // the append-only journal plus the derived lots/matches.
            val accounting = db.accountingDao()
            assertEquals(0, accounting.eventCount("0xabc"))
            accounting.insertEvent(
                AccountingEventEntity(
                    account = "0xabc", family = "EVM", chainId = 1, txHash = "0xhash",
                    legIndex = 0, timestampMillis = 42, kind = "ACQUIRE",
                    assetKey = "1:native", amountRaw = "1000", unitPriceUsd = "2.50",
                    priceTier = "EXACT", provenance = "JOURNAL",
                    feeAssetKey = null, feeAmountRaw = null, feeUsd = null,
                ),
            )
            val stored = accounting.eventsForAccountChain("0xabc", 1)
            assertEquals(1, stored.size)
            assertEquals("2.50", stored[0].unitPriceUsd)
            accounting.insertLots(
                listOf(
                    CostLotEntity("0xabc", "1:native", "k", 42, "1000", "2.50", "EXACT"),
                ),
            )
            assertEquals("1000", accounting.lotsForPool("0xabc", "1:native")[0].amountRaw)
        }
        db.close()
        context.deleteDatabase(dbName)
    }
}
