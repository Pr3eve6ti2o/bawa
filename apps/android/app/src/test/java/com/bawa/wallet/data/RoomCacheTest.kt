package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * B05 exit check, second half: the portfolio reads cold from Room with no
 * network involved — insert, close nothing, read back through the DAO the
 * UI observes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomCacheTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun coldReadFromRoomWithoutNetwork() = runBlocking {
        val account = "0xabc0000000000000000000000000000000000001"
        db.balanceDao().upsertAll(
            listOf(
                BalanceEntity(1, account, "", "ETH", 18, "1500000000000000000", 1000L),
                BalanceEntity(8453, account, "", "ETH", 18, "2500000000000000000", 1000L),
                BalanceEntity(1, account, "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48", "USDC", 6, "123456000", 1000L),
            ),
        )
        val cached = db.balanceDao().forAccount(account)
        assertEquals(3, cached.size)
        assertEquals("1500000000000000000", cached.first { it.chainId == 1L && it.tokenContract.isEmpty() }.balanceRaw)

        val observed = db.balanceDao().observeForAccount(account).first()
        assertEquals(3, observed.size)
        assertTrue(observed.any { it.symbol == "USDC" && it.balanceRaw == "123456000" })
    }

    @Test
    fun upsertReplacesStaleBalance() = runBlocking {
        val account = "0xabc0000000000000000000000000000000000002"
        db.balanceDao().upsertAll(listOf(BalanceEntity(1, account, "", "ETH", 18, "100", 1L)))
        db.balanceDao().upsertAll(listOf(BalanceEntity(1, account, "", "ETH", 18, "200", 2L)))
        val cached = db.balanceDao().forAccount(account)
        assertEquals(1, cached.size)
        assertEquals("200", cached[0].balanceRaw)
    }
}
