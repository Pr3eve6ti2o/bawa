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
 * G28: the v6 -> v7 migration carries the address book into
 * contacts WITHOUT data loss: every legacy row lands on a
 * contact, rows that shared a name become one contact with
 * several addresses, and the legacy table is gone afterwards
 * (Room's own schema validation runs as part of the open).
 * Strategy mirrors MigrationTest: a genuine v6 file built with
 * a raw helper (all v6 DDL verbatim from Migrations.kt), then
 * the production builder + ALL_MIGRATIONS.
 */
@RunWith(RobolectricTestRunner::class)
class ContactsMigrationTest {

    private val dbName = "contacts-migration-test.db"

    private val v6Ddl = listOf(
        "CREATE TABLE IF NOT EXISTS `balances` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `tokenContract` TEXT NOT NULL, `symbol` TEXT NOT NULL, `decimals` INTEGER NOT NULL, `balanceRaw` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `account`, `tokenContract`))",
        "CREATE TABLE IF NOT EXISTS `custom_tokens` (`chainId` INTEGER NOT NULL, `contract` TEXT NOT NULL, `symbol` TEXT NOT NULL, `name` TEXT NOT NULL, `decimals` INTEGER NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `contract`))",
        "CREATE TABLE IF NOT EXISTS `history_entries` (`chainId` INTEGER NOT NULL, `account` TEXT NOT NULL, `entryKey` TEXT NOT NULL, `hash` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, `fromAddr` TEXT NOT NULL, `toAddr` TEXT, `valueRaw` TEXT NOT NULL, `feeWei` TEXT, `status` TEXT NOT NULL, `method` TEXT, `kind` TEXT NOT NULL, `tokenContract` TEXT, `tokenSymbol` TEXT, `tokenDecimals` INTEGER, PRIMARY KEY(`chainId`, `account`, `entryKey`))",
        "CREATE TABLE IF NOT EXISTS `prices` (`chainId` INTEGER NOT NULL, `contract` TEXT NOT NULL, `usdPrice` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`chainId`, `contract`))",
        "CREATE TABLE IF NOT EXISTS `address_book` (`address` TEXT NOT NULL, `name` TEXT NOT NULL, PRIMARY KEY(`address`))",
        "CREATE TABLE IF NOT EXISTS `portfolio_snapshots` (`account` TEXT NOT NULL, `accountIndex` INTEGER NOT NULL, `timestampMillis` INTEGER NOT NULL, `totalUsd` TEXT NOT NULL, PRIMARY KEY(`account`, `timestampMillis`))",
        "CREATE TABLE IF NOT EXISTS `tx_notes` (`account` TEXT NOT NULL, `chainId` INTEGER NOT NULL, `txHash` TEXT NOT NULL, `note` TEXT NOT NULL, `category` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`account`, `chainId`, `txHash`))",
    )

    @Test
    fun v6AddressBookBecomesContactsWithoutLoss() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // 1. A real v6 database: three book rows, two of them
        //    sharing the name "Mom".
        //    (F5/DL-219: shared RoomMigrationHarness scaffold).
        RoomMigrationHarness.createLegacy(context, dbName, 6, v6Ddl) { raw ->
            raw.execSQL("INSERT INTO address_book VALUES ('0xbbb', 'Mom')")
            raw.execSQL("INSERT INTO address_book VALUES ('0xaaa', 'Mom')")
            raw.execSQL("INSERT INTO address_book VALUES ('0xccc', 'Bob')")
        }

        // 2. Open with the production builder: MIGRATION_6_7 runs
        //    and Room validates the v7 schema itself.
        val db = RoomMigrationHarness.openProduction(context, dbName)

        runBlocking {
            val dao = db.contactDao()
            val contacts = dao.allContacts()
            assertEquals(2, contacts.size)
            val byName = contacts.associateBy { it.name }
            assertTrue(byName.containsKey("Mom"))
            assertTrue(byName.containsKey("Bob"))
            // Migrated contacts carry no invented metadata.
            assertEquals("", byName["Mom"]!!.note)
            assertEquals(0L, byName["Mom"]!!.createdAtMillis)

            val addresses = dao.allAddresses()
            assertEquals(3, addresses.size)
            val momAddresses = addresses.filter { it.contactId == byName["Mom"]!!.id }
                .map { it.address }.sorted()
            assertEquals(listOf("0xaaa", "0xbbb"), momAddresses)
            // Legacy addresses had no chain scope: null = all EVM.
            assertTrue(addresses.all { it.chainId == null })
            assertEquals(
                byName["Bob"]!!.id,
                dao.contactIdForAddress("0xccc"),
            )

            // The derived legacy view reproduces the old book.
            val records = contacts.map { contact ->
                ContactRecord(
                    id = contact.id,
                    name = contact.name,
                    note = contact.note,
                    addresses = addresses.filter { it.contactId == contact.id }
                        .map { ContactAddressRecord(it.address, it.chainId) },
                )
            }
            assertEquals(
                listOf(
                    AddressBookEntity("0xccc", "Bob"),
                    AddressBookEntity("0xaaa", "Mom"),
                    AddressBookEntity("0xbbb", "Mom"),
                ),
                ContactShaping.deriveAddressBook(records),
            )
        }

        // 3. The legacy table is gone.
        var legacyTableExists = true
        db.openHelper.writableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'address_book'",
        ).use { cursor -> legacyTableExists = cursor.moveToFirst() }
        assertTrue("address_book must be dropped by MIGRATION_6_7", !legacyTableExists)

        db.close()
        context.deleteDatabase(dbName)
    }
}
