package com.bawa.wallet.tokens

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.send.ScreenLevel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIVE Add Token flow on Base: preview reads metadata from the contract and
 * screens it; after save, the token is tracked and resolvable.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddTokenRepositoryLiveTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TokenRepository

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
    fun addKnownTokenOnBase() = runBlocking {
        val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val preview = repo.previewCustomToken(Chain.BASE, baseUsdc)
        assertEquals("USDC", preview.info.symbol)
        assertEquals(6, preview.info.decimals)
        assertTrue("USDC screen should not be DANGER (was ${preview.screen})", preview.screen?.level != ScreenLevel.DANGER)

        repo.saveCustomToken(preview.info)
        val found = repo.find(8453, baseUsdc)
        assertNotNull(found)
        assertEquals("USDC", found!!.symbol)
        assertTrue(repo.trackedRefs().any { it.chainId == 8453L && it.contract.equals(baseUsdc, ignoreCase = true) })
        println("add-token OK: ${preview.info} screen=${preview.screen?.level}")
    }
}
