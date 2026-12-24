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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * PR-3 verification harness (branches/PR-3-asset-grouping.md):
 * content fixtures for the switcher + aggregate (grouped,
 * switch tap, single-variant negative, unpriced-variant
 * honesty), plus a real-app leg through a watch account
 * holding the same registry asset on several chains.
 */
class PR3AssetGroupingTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val points = (0 until 24).map { i ->
        ChartPoint(1_764_000_000L + i * 3600L, BigDecimal("1.00"))
    }

    private val stats = PairStats(
        pairAddress = "0x0000000000000000000000000000000000000000",
        chartPairAddress = "0x0000000000000000000000000000000000000000",
        dexId = "uniswap",
        priceUsd = BigDecimal("1.00"),
        changeH24 = BigDecimal("0.50"),
        changeH6 = null, changeH1 = null,
        volumeH24 = BigDecimal("1000000"),
        liquidityUsd = BigDecimal("5000000"),
        marketCap = BigDecimal("1000000000"),
        fdv = BigDecimal("1000000000"),
    )

    private fun usdc(
        chain: Chain,
        contract: String,
        rawBalance: BigInteger,
        usdValue: BigDecimal?,
    ) = AssetRow(
        chain = chain,
        token = null,
        symbol = "USDC",
        name = "USD Coin",
        contract = contract,
        rawBalance = rawBalance,
        decimals = 6,
        usdPrice = usdValue?.let { BigDecimal("1.00") },
        usdValue = usdValue,
    )

    private val baseUsdc = usdc(
        Chain.BASE, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        BigInteger("1459500000"), BigDecimal("1459.50"),
    )
    private val ethUsdc = usdc(
        Chain.ETHEREUM, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        BigInteger("500000000"), BigDecimal("500.00"),
    )

    private var selected: AssetRow? = null

    private fun page(
        asset: AssetRow,
        variants: List<AssetRow>,
        dark: Boolean = false,
    ) {
        selected = null
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 2600.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = emptyList(),
                        hideBalances = false,
                        stats = stats,
                        points = points,
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        accountScope = "Account 1",
                        groupVariants = variants,
                        onSelectVariant = { selected = it },
                    )
                }
            }
        }
    }

    @Test
    fun groupedPage_switcherAggregateAndBreakdown() {
        page(baseUsdc, listOf(ethUsdc, baseUsdc))
        rule.onNodeWithTag("token-network-switcher").assertIsDisplayed()
        rule.onNodeWithTag("token-network-1").assertExists()
        rule.onNodeWithTag("token-network-8453").assertExists()
        // The aggregate: exact cross-chain amount sum and the
        // sum of the per-chain values.
        rule.onNodeWithText("Across networks").performScrollTo()
        rule.onNodeWithText("1959.5 USDC", substring = true).performScrollTo()
        rule.onNodeWithText("1959.5 USDC", substring = true).assertIsDisplayed()
        rule.onNodeWithText("$1959.50", substring = true).performScrollTo()
        rule.onNodeWithText("$1959.50", substring = true).assertIsDisplayed()
        // The breakdown: one row per held variant.
        rule.onNodeWithTag("token-position-network-1").assertExists()
        rule.onNodeWithTag("token-position-network-8453").assertExists()
        save("pr3-grouped-usdc-light.png")
    }

    @Test
    fun groupedPage_dark() {
        page(baseUsdc, listOf(ethUsdc, baseUsdc), dark = true)
        rule.onNodeWithTag("token-network-switcher").assertIsDisplayed()
        rule.onNodeWithText("Across networks").performScrollTo()
        save("pr3-grouped-usdc-dark.png")
    }

    @Test
    fun switchTap_invokesOnSelectVariantWithThatRow() {
        page(baseUsdc, listOf(ethUsdc, baseUsdc))
        rule.onNodeWithTag("token-network-1").performClick()
        rule.waitForIdle()
        assertEquals(1L, selected?.chain?.chainId)
        assertEquals(ethUsdc.contract, selected?.contract)
    }

    @Test
    fun singleVariant_noSwitcherNoAggregate() {
        val wbtc = AssetRow(
            chain = Chain.ETHEREUM,
            token = null,
            symbol = "WBTC",
            name = "Wrapped BTC",
            contract = "0x2260FAC5E5542a773Aa44fBCfeDf7C193bc2C599",
            rawBalance = BigInteger("10000000"),
            decimals = 8,
            usdPrice = BigDecimal("97000"),
            usdValue = BigDecimal("9700"),
        )
        page(wbtc, emptyList())
        assertEquals(
            0,
            onAllNodesWithTag("token-network-switcher").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("Across networks").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun unpricedVariant_marksTotalIncompleteAndCountsPricedOnly() {
        val ethUnpriced = usdc(
            Chain.ETHEREUM, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
            BigInteger("500000000"), null,
        )
        page(baseUsdc, listOf(ethUnpriced, baseUsdc))
        rule.onNodeWithText("Across networks").performScrollTo()
        rule.onNodeWithText(
            "Some holdings aren't priced — the total counts priced holdings only.",
        ).performScrollTo()
        rule.onNodeWithText(
            "Some holdings aren't priced — the total counts priced holdings only.",
        ).assertIsDisplayed()
        // The amount total still sums both chains exactly…
        rule.onNodeWithText("1959.5 USDC", substring = true).performScrollTo()
        rule.onNodeWithText("1959.5 USDC", substring = true).assertIsDisplayed()
        // …but the value total counts the priced holding only:
        // Base's $1459.50, never a fabricated $1959.50.
        // "≈ $1459.50" legitimately appears three times on
        // this page (the position itself, its breakdown row,
        // and the priced-only total) — scroll via the first.
        rule.onAllNodesWithText("$1459.50", substring = true)[0].performScrollTo()
        assertTrue(
            rule.onAllNodesWithText("$1459.50", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("1959.50", substring = true).fetchSemanticsNodes().size,
        )
        save("pr3-grouped-unpriced.png")
    }

    private fun onAllNodesWithTag(tag: String) = rule.onAllNodes(hasTestTag(tag))
}

/**
 * Real-app leg: a watch account for a large public holder
 * (Binance hot wallet) whose portfolio carries the same
 * registry asset on several chains. Opening one variant's
 * page renders the switcher; tapping another pill swaps the
 * whole page — header network, and PR-2's Security section
 * re-rendered for the viewed network.
 */
@OptIn(ExperimentalTestApi::class)
class PR3WatchGroupingRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val holder = "0x28C6c06298d514Db089934071355E5743bf21d60"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tagCount(tag: String) =
        rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    private fun chipChainName(): String? {
        val nodes = rule.onAllNodes(hasTestTag("token-network-chip")).fetchSemanticsNodes()
        if (nodes.isEmpty()) return null
        val out = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.children.forEach(::walk)
        }
        walk(nodes.first())
        return out.firstOrNull()
    }

    @Test
    fun watchAccount_groupedPageAndSwitch() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithTag("welcome-watch").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 10_000)
        rule.onNodeWithTag("watch-address").performTextInput(holder)
        rule.onNodeWithTag("watch-name").performTextInput("Binance")
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitForHomeTotal(60_000)

        // Find a grouped asset page: try USDC, then USDT.
        val grouped = openFirstGroupedPage(listOf("USDC", "USDT"))
        assertTrue("no grouped asset page found in the watch portfolio", grouped)
        save("pr3-watch-grouped-before.png")

        // Swap to another network pill and prove the whole
        // page followed: the header chip names the new chain,
        // and the Security section renders for it.
        val before = chipChainName()
        val pillIds = listOf(1L, 8453L, 42161L, 10L, 137L, 56L, 43161L, 43114L, 59144L, 534352L, 5000L, 100L, 324L)
            .filter { tagCount("token-network-$it") > 0 }
        assertTrue("switcher pills expected", pillIds.size >= 2)
        var swapped = false
        for (id in pillIds) {
            rule.onNodeWithTag("token-network-$id").performClick()
            rule.waitForIdle()
            Thread.sleep(2_000)
            val now = chipChainName()
            if (now != null && now != before) {
                swapped = true
                break
            }
        }
        assertTrue("the page never swapped networks (chip stayed '$before')", swapped)
        // PR-2's Security section is per viewed network: it
        // renders on the swapped page too (both candidate
        // networks here are Blockscout-covered or chipped —
        // either way the section exists once settled).
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline && tagCount("token-security") == 0) {
            rule.onRoot().performTouchInput { swipeUp() }
            rule.waitForIdle()
            Thread.sleep(1_000)
        }
        assertTrue("no Security section on the swapped page", tagCount("token-security") > 0)
        save("pr3-watch-grouped-after.png")
    }

    /** Opens the first held row for [symbols] whose page shows the switcher. */
    private fun openFirstGroupedPage(symbols: List<String>): Boolean {
        for (symbol in symbols) {
            // Wait for at least one row of this symbol.
            val deadline = System.currentTimeMillis() + 120_000
            var rows = 0
            while (System.currentTimeMillis() < deadline) {
                rows = rule.onAllNodesWithText(symbol).fetchSemanticsNodes().size
                if (rows > 0) break
                Thread.sleep(3_000)
                rule.waitForIdle()
            }
            if (rows == 0) continue
            rule.onAllNodesWithText(symbol)[0].performClick()
            // The detail page: give the switcher time to appear.
            val until = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < until) {
                if (tagCount("token-network-switcher") > 0) return true
                Thread.sleep(2_000)
                rule.waitForIdle()
            }
            // Not grouped for this symbol — back out and try next.
            InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            rule.waitForIdle()
        }
        return false
    }
}
