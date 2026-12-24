package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G11: stats + states. The grid names its pool and uses the
 * spec's trimmed compact figures; an answered empty (NO_DATA)
 * and a thrown fetch (FAILED) are different page states; a
 * price older than its threshold badges itself stale.
 */
class G11StatsStatesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val asset = AssetRow(
        chain = Chain.BASE, token = null, symbol = "USDC", name = "USD Coin",
        contract = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        rawBalance = BigInteger("1459500000"), decimals = 6,
        usdPrice = BigDecimal("1.00"), usdValue = BigDecimal("1459.50"),
    )

    private val points = (0 until 24).map { i ->
        ChartPoint(1_764_000_000L + i * 3600L, BigDecimal("1.00"))
    }

    private fun fullStats(now: Long) = PairStats(
        pairAddress = "0x0000000000000000000000000000000000000000",
        chartPairAddress = "0x0000000000000000000000000000000000000000",
        dexId = "uniswap",
        priceUsd = BigDecimal("1.00"),
        changeH24 = BigDecimal("0.50"),
        changeH6 = null, changeH1 = null,
        volumeH24 = BigDecimal("45600000"),
        liquidityUsd = BigDecimal("5000000"),
        marketCap = BigDecimal("1230000000"),
        fdv = BigDecimal("2500000000"),
        pairBaseSymbol = "USDC",
        pairQuoteSymbol = "WETH",
        tradesH24 = 21376,
        pairCreatedAtMillis = now - 400L * 86_400_000L,
    )

    private fun page(stats: PairStats?, marketUi: AssetMarketUi?) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = emptyList(),
                        hideBalances = false,
                        stats = stats,
                        points = if (stats != null) points else emptyList(),
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        marketUi = marketUi,
                    )
                }
            }
        }
    }

    private fun marketUi(
        stats: PairStats?,
        outcome: StatsOutcome,
        statsAt: Long? = null,
    ) = AssetMarketUi(
        assetKey = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
        stats = stats,
        points = if (stats != null) points else emptyList(),
        range = ChartRange.H24,
        loading = false,
        statsOutcome = outcome,
        statsAtMillis = statsAt,
        chartAtMillis = statsAt,
    )

    @Test
    fun statsGridNamesItsPoolAndUsesSpecFigures() {
        val now = System.currentTimeMillis()
        val stats = fullStats(now)
        page(stats, marketUi(stats, StatsOutcome.OK, statsAt = now))
        // R3: R2's price/chart blocks pushed the grid below
        // the fold; scroll to it, asserts unchanged.
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("USDC/WETH · uniswap · Base"))
        rule.onNodeWithText("USDC/WETH · uniswap · Base").assertIsDisplayed()
        // The stats card is one tall LazyColumn item: each
        // row is scrolled into view before its assert.
        rule.onNodeWithText("Pool liquidity").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("$5M").performScrollTo().assertIsDisplayed()
        // DU-2's re-layout (chart above position, rung-1 card)
        // moved the fold one row up: the volume row now starts
        // below the window and is scrolled into view first
        // (VM verification 4 Dec; label and figure unchanged).
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Pool volume (24h)"))
        rule.onNodeWithText("Pool volume (24h)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("$45.6M").performScrollTo().assertIsDisplayed()
        // The grid's lower rows sit below the fold of the
        // page's LazyColumn. The grid is one list item, so
        // one scroll to its LAST value brings every row into
        // view; scrolling to a label instead leaves that
        // label's value at the fold (observed on three
        // successive asserts).
        val ageText = PoolAge.format(now - 400L * 86_400_000L, now)!!
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(ageText))
        rule.onNodeWithText("Market cap").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("$1.23B").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("$2.5B").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Pool trades (24h)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("21,376").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Pool age").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(ageText).performScrollTo().assertIsDisplayed()
        save("g11-stats-grid.png")
    }

    @Test
    fun noDataIsItsOwnState() {
        page(null, marketUi(null, StatsOutcome.NO_DATA))
        rule.onNodeWithText("No reliable price").performScrollTo()
            .assertIsDisplayed()
        // R3: makeover round 2 made NO_DATA render nothing
        // in the stats section — "No reliable price" is the
        // one verdict, distinct from FAILED's unavailable.
        rule.onNodeWithText("No pool data").assertDoesNotExist()
        rule.onNodeWithText("Market data unavailable for this token.")
            .assertDoesNotExist()
        save("g11-no-data.png")
    }

    @Test
    fun failedIsNotNoData() {
        page(null, marketUi(null, StatsOutcome.FAILED))
        rule.onNodeWithText("Market data unavailable for this token.").assertIsDisplayed()
        rule.onNodeWithTag("freshness-stats").assertIsDisplayed()
        rule.onNodeWithText("Update failed").assertIsDisplayed()
        save("g11-failed.png")
    }

    @Test
    fun stalePriceBadgesItself() {
        val now = System.currentTimeMillis()
        val stats = fullStats(now)
        page(stats, marketUi(stats, StatsOutcome.OK, statsAt = now - 10 * 60_000L))
        rule.onNodeWithTag("freshness-price").assertIsDisplayed()
        rule.onNodeWithTag("freshness-price")
            .assertTextContains("Stale · As of", substring = true)
        // VA-07: ONE freshness line total (worse state wins)
        // — at 10 min exactly one "Stale · As of" node.
        rule.onNodeWithTag("freshness-chart-live").assertDoesNotExist()
        assertEquals(
            1,
            rule.onAllNodesWithText("Stale · As of", substring = true)
                .fetchSemanticsNodes().size,
        )
        save("g11-stale-price.png")
    }
}
