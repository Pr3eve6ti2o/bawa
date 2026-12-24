package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * G30: the accounting store's sanctioned mutations (design
 * §4.3/§7.2) — the fee fill only fills a still-null fee, and the
 * price upgrade only moves UNKNOWN -> ESTIMATED. Everything else
 * about the journal is append-only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountingStoreTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addMigrations(*ALL_MIGRATIONS)
            .build()
    }

    @After
    fun tearDown() = db.close()

    private fun event(
        tier: String = "UNKNOWN",
        price: String? = null,
        feeAmount: String? = null,
    ) = AccountingEventEntity(
        account = "0xabc", family = "EVM", chainId = 1, txHash = "0xh",
        legIndex = 0, timestampMillis = 42, kind = "DISPOSE",
        assetKey = "1:native", amountRaw = "1000", unitPriceUsd = price,
        priceTier = tier, provenance = "JOURNAL",
        feeAssetKey = null, feeAmountRaw = feeAmount, feeUsd = null,
    )

    @Test
    fun feeFillOnlyFillsAStillNullFee() = runBlocking {
        val dao = db.accountingDao()
        dao.insertEvent(event())
        dao.fillEventFee("0xabc", 1, "0xh", 0, "DISPOSE", "1:native", "21", "0.05")
        var stored = dao.event("0xabc", 1, "0xh", 0, "DISPOSE")!!
        assertEquals("21", stored.feeAmountRaw)
        assertEquals("0.05", stored.feeUsd)
        // A second fill must not overwrite the first fee.
        dao.fillEventFee("0xabc", 1, "0xh", 0, "DISPOSE", "1:native", "99", "9.99")
        stored = dao.event("0xabc", 1, "0xh", 0, "DISPOSE")!!
        assertEquals("21", stored.feeAmountRaw)
    }

    @Test
    fun priceUpgradeOnlyMovesUnknownToEstimated() = runBlocking {
        val dao = db.accountingDao()
        dao.insertEvent(event())
        dao.upgradeEventPrice("0xabc", 1, "0xh", 0, "DISPOSE", "2500")
        val stored = dao.event("0xabc", 1, "0xh", 0, "DISPOSE")!!
        assertEquals("ESTIMATED", stored.priceTier)
        assertEquals("2500", stored.unitPriceUsd)

        // An EXACT (journal) price is never touched by the upgrade.
        val db2Event = event(tier = "EXACT", price = "2400")
        dao.replaceEvent(db2Event)
        dao.upgradeEventPrice("0xabc", 1, "0xh", 0, "DISPOSE", "9999")
        val exact = dao.event("0xabc", 1, "0xh", 0, "DISPOSE")!!
        assertEquals("EXACT", exact.priceTier)
        assertEquals("2400", exact.unitPriceUsd)
        assertNull(exact.feeAmountRaw)
    }

    @Test
    fun domainRoundTripPreservesEveryField() = runBlocking {
        val dao = db.accountingDao()
        dao.insertEvent(
            event(tier = "ESTIMATED", price = "12.5", feeAmount = "7"),
        )
        val domain = dao.eventsForAccountChain("0xabc", 1).single().toDomain(3L)
        assertEquals(3L, domain.id)
        assertEquals("12.5", domain.unitPriceUsd!!.toPlainString())
        assertEquals("7", domain.feeAmountRaw!!.toString())
        assertEquals(domain, domain.toEntity().toDomain(3L))
    }
}
