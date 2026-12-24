package com.bawa.wallet.tokens

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.nonevm.CustomSplToken
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DEEPTEST fixes-b: SPL add-by-mint persistence in the shared
 * custom_tokens table under the Solana sentinel — exact-case
 * mint, invisible to EVM tracked/custom lists, remove/re-add.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SplCustomTokenRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TokenRepository

    // pump.fun fixture mint (repos-memecoins.md §2.2 S3).
    private val pumpMint = "62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump"
    private val token = CustomSplToken(pumpMint, "PUMP", "Pump Community", 6, named = true)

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
    fun saveListRemoveReAddExactCase() = runBlocking {
        repo.saveSplCustomToken(token)
        val listed = repo.splCustomTokens()
        assertEquals(1, listed.size)
        // Base58 case preserved exactly (never lowercased).
        assertEquals(pumpMint, listed[0].mint)
        assertEquals("PUMP", listed[0].symbol)
        assertEquals(6, listed[0].decimals)
        assertTrue(listed[0].named)
        assertTrue(repo.isSplCustomToken(pumpMint))

        repo.removeSplCustomToken(pumpMint)
        assertTrue(repo.splCustomTokens().isEmpty())
        assertFalse(repo.isSplCustomToken(pumpMint))

        // Re-add after remove works (upsert).
        repo.saveSplCustomToken(token)
        assertEquals(listOf(pumpMint), repo.splCustomTokens().map { it.mint })
    }

    @Test
    fun splCustomNeverEntersEvmLists() = runBlocking {
        repo.saveSplCustomToken(token)
        assertTrue(repo.customTokens().none { it.contract == pumpMint })
        assertTrue(repo.trackedTokens().none { it.contract == pumpMint })
        assertTrue(repo.trackedRefs().none { it.contract == pumpMint.lowercase() })
        assertFalse(repo.isCustomToken(TokenRepository.SOLANA_CHAIN_ID, pumpMint))
    }

    @Test
    fun evmSaveRefusesSolanaSentinel() = runBlocking {
        val refused = runCatching {
            repo.saveCustomToken(
                TokenInfo(TokenRepository.SOLANA_CHAIN_ID, pumpMint, "PUMP", "Pump", 6),
            )
        }.isFailure
        assertTrue(refused)
        assertTrue(repo.splCustomTokens().isEmpty())
    }

    @Test
    fun unnamedMintRoundTripsAsUnnamed() = runBlocking {
        val unnamed = CustomSplToken(
            pumpMint, pumpMint.take(4).uppercase(),
            com.bawa.wallet.nonevm.SplTokens.unnamedLabel(pumpMint),
            6, named = false,
        )
        repo.saveSplCustomToken(unnamed)
        assertFalse(repo.splCustomTokens()[0].named)
    }
}
