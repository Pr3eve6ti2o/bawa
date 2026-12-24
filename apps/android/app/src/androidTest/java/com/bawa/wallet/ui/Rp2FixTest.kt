package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.MarketService
import com.bawa.wallet.prices.PriceService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/**
 * RP2 fix verification (audit 2026-12), real app + live
 * services — the companion to the investigation's Rp2ReproTest.
 *
 * The logo proof is the watch-account portfolio: a watched
 * address's ERC-20 rows are DB-fed (lowercase contracts),
 * which is exactly the surface class that 404'd every logo
 * before RP2-1. The watched address is the well-known
 * 0xd8dA…6045 account, whose Ethereum ERC-20 holdings (USDC /
 * USDT / DAI / WETH — all four were 404-before tokens) make
 * at least one previously-broken row available; the test
 * takes whichever appears first. Captures land in the app's
 * external files dir as rp2fix-*.png (the verification stage
 * pulls them into audit-2026-12/captures-fix-rp2/).
 *
 * The service proof is live in the B20LiveMarketTest
 * tradition: Gnosis stats must now come back priced with a
 * chart pool (RP2-6), and Mantle's native must price through
 * the new WMNT registry entry (RP2-7).
 */
@OptIn(ExperimentalTestApi::class)
class Rp2FixTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun saveTop(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun importWallet() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
    }

    @Test
    fun watchPortfolioShowsRealErc20Logos() {
        importWallet()

        // Accounts → add the watch account (the G31 drive).
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasTestTag("watch-address"), 15_000,
        )
        rule.onNodeWithTag("watch-address").performScrollTo()
        rule.onNodeWithTag("watch-address").performTextInput(vitalik)
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Watching", substring = true), 15_000)
        rule.onNodeWithText("← Portfolio").performScrollTo()
        rule.onNodeWithText("← Portfolio").performClick()

        // Wait for a DB-fed ERC-20 row of a previously-404
        // token, then give Coil time to fetch the real logos.
        // The rows sit below the fold of the assets list (the
        // hero, strip and search take the first screen), so
        // the list is scrolled to the row — an uncomposed
        // LazyColumn item has no semantics node to find.
        val names = listOf("USD Coin", "Tether USD", "Dai Stablecoin", "Wrapped Ether")
        rule.waitUntilExactlyOneExists(hasText("assets", substring = true), 60_000)
        var scrolledTo: String? = null
        for (name in names) {
            val hit = runCatching {
                rule.onNode(androidx.compose.ui.test.hasScrollAction())
                    .performScrollToNode(hasText(name))
            }.isSuccess
            if (hit) {
                scrolledTo = name
                break
            }
        }
        assertTrue("no previously-404 ERC-20 row found in the assets list", scrolledTo != null)
        Thread.sleep(10_000)
        saveTop("rp2fix-watch-portfolio.png")

        // Open the token page for the same row: its header icon
        // is the other DB-fed surface the investigation named.
        val name = names.first {
            rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithText(name)[0].performClick()
        rule.waitUntilExactlyOneExists(hasText("Your position"), 30_000)
        Thread.sleep(8_000)
        saveTop("rp2fix-token-page.png")
    }
}

class Rp2FixLiveServiceTest {

    private val wxdai = "0xe91d153e0b41518a2ce8dd3d7944fa863463a97d"
    private val usdcGnosis = "0xddafbb505ad214d7b80b1f830fccc89b60fb7a83"

    private fun inBand(price: BigDecimal?, low: String, high: String): Boolean =
        price != null && price > BigDecimal(low) && price < BigDecimal(high)

    @Test
    fun gnosisStatsAndPricesLive() = runBlocking {
        // RP2-6: DexScreener has no Gnosis pairs for WXDAI;
        // the GT fallback must return stats — priced, and
        // with a chart pool for the token page / G30 closes.
        val stats = MarketService().fetchStats(
            Chain.GNOSIS, "0xe91D153E0b41518A2Ce8Dd3D7944Fa863463a97d",
        )
        assertNotNull("Gnosis WXDAI stats must exist via the GT fallback", stats)
        assertTrue("WXDAI near peg", inBand(stats!!.priceUsd, "0.90", "1.10"))
        assertNotNull("Gnosis chart pool must exist", stats.chartPairAddress)

        // RP2-6 + RP2-7 through the portfolio path: both
        // Gnosis registry tokens price, and Mantle's native
        // prices at all (it never could before WMNT).
        val prices = PriceService().fetchPrices(
            listOf(Chain.GNOSIS, Chain.MANTLE),
            setOf(100L to wxdai, 100L to usdcGnosis),
        )
        assertTrue("WXDAI priced", inBand(prices[100L to wxdai], "0.90", "1.10"))
        assertTrue("Gnosis USDC priced", inBand(prices[100L to usdcGnosis], "0.90", "1.10"))
        val mnt = prices[5000L to PriceService.NATIVE_KEY]
        assertNotNull("Mantle native must price via WMNT", mnt)
        assertTrue("MNT price positive", mnt!!.signum() > 0)
    }
}
