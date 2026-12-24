package com.bawa.wallet.prices

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.data.PriceEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/**
 * DEEP-FIX (DL-135): a corrupt stored price row is skipped by
 * the cache read, never fatal — pre-fix, BigDecimal(usdPrice)
 * threw NumberFormatException out of cachedPrices and took
 * down the whole chain's cached prices.
 */
@RunWith(RobolectricTestRunner::class)
class CachedPricesCorruptRowTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun corruptRowIsSkippedAndGoodRowsSurvive() = runBlocking {
        db.priceDao().upsertAll(
            listOf(
                PriceEntity(8453, "native", "3000.5", 1L),
                PriceEntity(8453, "0xcorrupt", "not-a-price", 1L),
                PriceEntity(8453, "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", "1.00", 1L),
            ),
        )
        val service = PriceService(db = db)
        val prices = service.cachedPrices(Chain.BASE)
        assertEquals(2, prices.size)
        assertEquals(0, BigDecimal("3000.5").compareTo(prices[8453L to "native"]))
        assertEquals(
            0,
            BigDecimal("1.00").compareTo(
                prices[8453L to "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"],
            ),
        )
    }
}
