package com.bawa.wallet.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.tokens.TokenInfo
import com.bawa.wallet.tokens.TokenRepository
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
 * DEEP-FIX data-wave pins: DL-111 (the AUD-023 eviction's
 * chain-scoped row source) and DL-117 (token removal evicts
 * the token's cached price row).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataDeepFixTest {

    private lateinit var db: AppDatabase
    private val account = "0x1111111111111111111111111111111111111111"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun forAccountChainReturnsOnlyThatChainsRows() = runBlocking {
        db.balanceDao().upsertAll(
            listOf(
                BalanceEntity(8453, account, "0xaaa", "AAA", 18, "1", 1L),
                BalanceEntity(1, account, "0xbbb", "BBB", 18, "2", 1L),
                BalanceEntity(8453, account, "", "ETH", 18, "3", 1L),
            ),
        )
        val rows = db.balanceDao().forAccountChain(account, 8453)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.chainId == 8453L })
    }

    @Test
    fun removeCustomTokenEvictsItsPriceRow() = runBlocking {
        val repo = TokenRepository(db)
        val contract = "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        repo.saveCustomToken(TokenInfo(8453, contract, "TKN", "Token", 18))
        db.priceDao().upsertAll(
            listOf(
                PriceEntity(8453, contract.lowercase(), "1.23", 1L),
                PriceEntity(8453, "native", "3000", 1L),
            ),
        )
        repo.removeCustomToken(8453, contract)
        val remaining = db.priceDao().forChain(8453)
        assertEquals(listOf("native"), remaining.map { it.contract })
    }
}
