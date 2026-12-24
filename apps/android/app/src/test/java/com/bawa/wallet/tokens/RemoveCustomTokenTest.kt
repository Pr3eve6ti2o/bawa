package com.bawa.wallet.tokens

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.data.BalanceEntity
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
 * DEEP-LEVEL Job 5, Wave 2A — F-07: TokenRepository.removeCustomToken
 * had zero callers and zero tests, so its AUD-023 cleanup behaviour
 * (the removed token's balance rows go with it, for EVERY account)
 * was entirely unverified. This pins the data-layer behaviour; the
 * UI removal affordance that would call it is a recorded follow-up
 * (see deep-level/JOB5-WAVE2A.md), not part of this wave.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemoveCustomTokenTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TokenRepository

    private val account1 = "0x1111111111111111111111111111111111111111"
    private val account2 = "0x2222222222222222222222222222222222222222"
    private val contract = "0xaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    private val contractLower = contract.lowercase()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TokenRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun removeCustomTokenDeletesTokenAndAllItsBalanceRows() = runBlocking {
        repo.saveCustomToken(TokenInfo(8453, contract, "TKN", "Token", 18))
        assertTrue(repo.customTokens().any { it.contract == contractLower })

        // The token's balance rows under two accounts, plus an
        // unrelated native row that must survive.
        db.balanceDao().upsertAll(
            listOf(
                BalanceEntity(8453, account1, contractLower, "TKN", 18, "100", 1L),
                BalanceEntity(8453, account2, contractLower, "TKN", 18, "200", 1L),
                BalanceEntity(8453, account1, "", "ETH", 18, "300", 1L),
            ),
        )

        // Removal is invoked with the checksummed contract, as a
        // UI caller would hold it; the repository lowercases.
        repo.removeCustomToken(8453, contract)

        assertTrue(repo.customTokens().none { it.chainId == 8453L && it.contract == contractLower })
        // AUD-023: no balance row for the removed token remains
        // under ANY account (a leftover row would keep the
        // removed token's balance in unfiltered portfolio sums).
        assertTrue(db.balanceDao().forAccount(account1).none { it.tokenContract == contractLower })
        assertTrue(db.balanceDao().forAccount(account2).none { it.tokenContract == contractLower })
        // The unrelated native row is untouched.
        val surviving = db.balanceDao().forAccount(account1)
        assertEquals(1, surviving.size)
        assertEquals("", surviving[0].tokenContract)
    }

    @Test
    fun removeCustomTokenLeavesOtherTokensAlone() = runBlocking {
        val other = "0xbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        repo.saveCustomToken(TokenInfo(8453, contract, "TKN", "Token", 18))
        repo.saveCustomToken(TokenInfo(8453, other, "OTH", "Other", 6))
        db.balanceDao().upsertAll(
            listOf(
                BalanceEntity(8453, account1, other.lowercase(), "OTH", 6, "500", 1L),
            ),
        )

        repo.removeCustomToken(8453, contract)

        assertEquals(listOf(other.lowercase()), repo.customTokens().map { it.contract })
        assertEquals(1, db.balanceDao().forAccount(account1).size)
    }

    // DEEP-FIX (DL-107): find() resolves a shadowed contract
    // to the CUSTOM entry — the trackedTokens precedence.
    // Pre-fix the bundled entry won and the two lookups
    // disagreed.
    @Test
    fun findPrefersTheCustomEntryOverTheBundledOne() = runBlocking {
        val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        repo.saveCustomToken(TokenInfo(8453, usdcBase, "MYUSD", "My USD", 6))
        val found = repo.find(8453, usdcBase)
        assertEquals("MYUSD", found?.symbol)
        // And trackedTokens shows exactly one entry for the
        // contract — the custom one.
        val tracked = repo.trackedTokens().filter {
            it.chainId == 8453L && it.contract.equals(usdcBase, ignoreCase = true)
        }
        assertEquals(1, tracked.size)
        assertEquals("MYUSD", tracked[0].symbol)
    }

    // DEEP-FIX (DL-108): toRef normalises the contract to
    // lowercase at the single construction site.
    @Test
    fun toRefLowercasesTheContract() {
        val info = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        assertEquals("0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", info.toRef().contract)
    }

    // DEEP-FIX (DL-020): the remove action's visibility rule —
    // custom contracts count (any case), bundled ones never do.
    @Test
    fun isCustomTokenMatchesOnlyUserAddedContracts() = runBlocking {
        repo.saveCustomToken(TokenInfo(8453, contract, "TKN", "Token", 18))
        assertTrue(repo.isCustomToken(8453, contract))
        assertTrue(repo.isCustomToken(8453, contractLower))
        assertTrue(!repo.isCustomToken(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"))
        assertTrue(!repo.isCustomToken(1, contract))
    }
}
