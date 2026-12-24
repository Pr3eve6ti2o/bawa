package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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
 * UI2-8: the token page's failure states carry their own
 * recovery. The chart-failed and stats-failed states render
 * a Retry control wired to the page's one refresh (the same
 * callback pull-to-refresh invokes — in this harness the
 * callback is the test's own counter, and the wiring under
 * test is that both triggers reach it); a tap on Retry in
 * the chart-failed state recovers the chart. The landed
 * state has no Retry anywhere: the control exists only in
 * the failure states.
 */
@OptIn(ExperimentalTestApi::class)
class UI2TokenRefreshTest {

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

    private fun fullStats() = PairStats(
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
        pairCreatedAtMillis = System.currentTimeMillis() - 400L * 86_400_000L,
    )

    private fun marketUi(
        stats: PairStats?,
        chartPoints: List<ChartPoint>,
        outcome: StatsOutcome,
        chartFailed: Boolean = false,
        statsAt: Long? = null,
    ) = AssetMarketUi(
        assetKey = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
        stats = stats,
        points = chartPoints,
        range = ChartRange.H24,
        loading = false,
        statsOutcome = outcome,
        statsAtMillis = statsAt,
        chartAtMillis = statsAt,
        chartFailed = chartFailed,
    )

    @Test
    fun chartFailedStateOffersRetryAndRecovers() {
        val now = System.currentTimeMillis()
        val stats = fullStats()
        var chartFailed by mutableStateOf(true)
        var refreshes = 0
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = emptyList(),
                        hideBalances = false,
                        stats = stats,
                        points = if (chartFailed) emptyList() else points,
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onRefresh = {
                            refreshes++
                            chartFailed = false
                        },
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        marketUi = marketUi(
                            stats,
                            if (chartFailed) emptyList() else points,
                            StatsOutcome.OK,
                            chartFailed = chartFailed,
                            statsAt = now,
                        ),
                    )
                }
            }
        }
        rule.onNodeWithText("Update failed").assertIsDisplayed()
        rule.onNodeWithTag("token-chart-retry").assertIsDisplayed()
        save("ui2-token-chart-failed-light.png")
        rule.onNodeWithTag("token-chart-retry").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, refreshes)
        // The recovered chart replaces the failed state: no
        // failure text remains anywhere on the page.
        rule.onNodeWithText("Update failed").assertDoesNotExist()
        rule.onNodeWithTag("token-chart-retry").assertDoesNotExist()
        save("ui2-token-chart-recovered-light.png")
    }

    @Test
    fun statsFailedStateOffersRetry() {
        var refreshes = 0
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = emptyList(),
                        hideBalances = false,
                        stats = null,
                        points = emptyList(),
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onRefresh = { refreshes++ },
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        marketUi = marketUi(null, emptyList(), StatsOutcome.FAILED),
                    )
                }
            }
        }
        rule.onNodeWithText("Market data unavailable for this token.").assertIsDisplayed()
        rule.onNodeWithText("Update failed").assertIsDisplayed()
        rule.onNodeWithTag("token-stats-retry").assertIsDisplayed()
        save("ui2-token-stats-failed-light.png")
        rule.onNodeWithTag("token-stats-retry").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun chartFailedStateOffersRetryDark() {
        val now = System.currentTimeMillis()
        val stats = fullStats()
        rule.setContent {
            BawaWalletTheme(darkTheme = true) {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
                    AssetDetailContent(
                        asset = asset,
                        history = emptyList(),
                        hideBalances = false,
                        stats = stats,
                        points = emptyList(),
                        portfolioTotalUsd = BigDecimal("5850"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onRefresh = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        marketUi = marketUi(
                            stats, emptyList(), StatsOutcome.OK,
                            chartFailed = true, statsAt = now,
                        ),
                    )
                }
            }
        }
        rule.onNodeWithText("Update failed").assertIsDisplayed()
        rule.onNodeWithTag("token-chart-retry").assertIsDisplayed()
        save("ui2-token-chart-failed-dark.png")
    }

    @Test
    fun landedStateHasNoRetryAndPullToRefreshFiresTheSameRefresh() {
        val now = System.currentTimeMillis()
        val stats = fullStats()
        var refreshes = 0
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1600.dp)) {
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
                        onRefresh = { refreshes++ },
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        marketUi = marketUi(stats, points, StatsOutcome.OK, statsAt = now),
                    )
                }
            }
        }
        // Retry exists only in the failure states.
        rule.onNodeWithText("Retry").assertDoesNotExist()
        // The pull-to-refresh box wraps the page, and a pull
        // reaches the same onRefresh the Retry buttons call.
        // The gesture is V4PullToRefreshTest's proven form: a
        // 1000 px pull from near the top of the container.
        rule.onNodeWithTag("token-pull-refresh").assertExists()
        rule.onNodeWithTag("token-pull-refresh")
            .performTouchInput { swipeDown(startY = 200f, endY = 1200f) }
        rule.waitUntil(10_000) { refreshes == 1 }
        assertEquals(1, refreshes)
    }
}
