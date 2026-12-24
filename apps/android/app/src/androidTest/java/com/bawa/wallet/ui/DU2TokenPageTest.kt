package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.ChartScrubPolicy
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
 * DU-2: the token page simplification (spec §5.2). The chart
 * (with its range control) sits above the position card; the
 * card is the page's one raised widget holding balance /
 * share / the G30 block; the actions are four QuickActions in
 * one row (Send · Swap · Receive · Alert — the full-width
 * "Price alert" button is gone); the chart stepper is two
 * icon buttons (click steps, long-press jumps to the ends);
 * the Market stats render as SheetFact rows.
 */
class DU2TokenPageTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val t0 = 1_764_000_000L

    // Fourteen hourly points, closes 100..113 — step i reads
    // exactly +i.00% against the first point (G10's math).
    private val points = (0..13).map { i ->
        ChartPoint(t0 + i * 3600L, BigDecimal(100 + i))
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
        pairBaseSymbol = "USDC",
        pairQuoteSymbol = "WETH",
        tradesH24 = 1234,
        pairCreatedAtMillis = t0 * 1000,
    )

    private val asset = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = "USDC",
        name = "USD Coin",
        contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        rawBalance = BigInteger("1459500000"),
        decimals = 6,
        usdPrice = BigDecimal("1.00"),
        usdValue = BigDecimal("1459.50"),
    )

    private fun page(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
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
                        accountScope = "Base · Account 1",
                    )
                }
            }
        }
    }

/** Batch 3: drive the plot's TalkBack custom action. */
    private fun chartAction(label: String) {
        val node = rule.onNodeWithTag("chart-plot").fetchSemanticsNode()
        val actions = node.config[
            androidx.compose.ui.semantics.SemanticsActions.CustomActions
        ]
        val action = actions.first { it.label == label }
        rule.runOnIdle { action.action() }
        rule.waitForIdle()
    }

    @Test
    fun chartAbovePositionActionsAsOneQuickActionRow() {
        page()
        // Order (§5.2): price → chart/range → position → actions.
        val rangeTop = rule.onNodeWithText("24H").fetchSemanticsNode().boundsInWindow.top
        val positionTop = rule.onNodeWithText("Your position", ignoreCase = true)
            .fetchSemanticsNode().boundsInWindow.top
        assertTrue("range ($rangeTop) above position ($positionTop)", rangeTop < positionTop)
        val sendTop = rule.onNodeWithText("Send").fetchSemanticsNode().boundsInWindow.top
        assertTrue("actions ($sendTop) above position ($positionTop)", sendTop < positionTop)
        rule.onNodeWithText("Send").assertIsDisplayed()
        rule.onNodeWithText("Swap").assertIsDisplayed()
        rule.onNodeWithText("Receive").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Alert").fetchSemanticsNodes().size,
        )
        save("du2-token-light.png")
    }

    @Test
    fun stepperRemovedTalkBackActionsStep() {
        page()
        // Batch 3 (minor12h item 4): no visible stepper
        // buttons below the chart, no "Price points" label.
        assertEquals(
            0,
            rule.onAllNodesWithTag("explore-previous")
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithTag("explore-next")
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("Price points")
                .fetchSemanticsNodes().size,
        )
        // TalkBack custom actions still step exactly.
        chartAction("Next point")
        rule.onNodeWithText("+0.00%", substring = true).assertIsDisplayed()
        rule.onNodeWithText(
            ChartScrubPolicy.formatTimestamp(t0), substring = true,
        ).assertIsDisplayed()
        chartAction("Next point")
        rule.onNodeWithText("+1.00%", substring = true).assertIsDisplayed()
        chartAction("Latest point")
        rule.onNodeWithText("+13.00%", substring = true).assertIsDisplayed()
        chartAction("First point")
        rule.onNodeWithText("+0.00%", substring = true).assertIsDisplayed()
        save("du2-token-stepper-removed.png")
    }

    @Test
    fun statsRenderAsFactRows() {
        page()
        // Each row is scrolled into view before its assertion
        // (VM verification 4 Dec: the fact rows below the
        // first sit off-screen after a single scroll).
        rule.onNodeWithTag("stats-pool-context").performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText("Pool liquidity").performScrollTo().assertIsDisplayed()
        // Wave2 finer-details: trades/pool-age are one tap
        // deeper in the Market Details expander.
        rule.onNodeWithTag("token-market-details").performScrollTo()
            .performClick()
        rule.onNodeWithText("Trades (24h)").performScrollTo()
            .assertIsDisplayed()
        rule.onNodeWithText("Pool age").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun darkCapture() {
        page(dark = true)
        rule.onNodeWithText("Send").assertIsDisplayed()
        save("du2-token-dark.png")
    }
}
