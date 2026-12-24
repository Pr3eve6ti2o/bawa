package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.ActivityFeed
import com.bawa.wallet.history.ChainFeedSection
import com.bawa.wallet.history.ChainLoadStatus
import com.bawa.wallet.history.ChainNotice
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.ui.screens.ActivityFeedContent
import com.bawa.wallet.ui.screens.ActivityNoticesSheetContent
import com.bawa.wallet.ui.screens.AssetDetailContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId

/**
 * VU7d: the Activity feed's per-chain notice paragraphs are
 * one summary chip (the chains' verbatim lines live in the
 * Coverage sheet), and the token page's pool-context line is
 * a neutral chip carrying the same string. Light + dark
 * captures for both surfaces. The token page's position card
 * is G30's surface and is not touched or asserted here.
 */
/** The feed's facet-chip row is a second, horizontal scrollable
 *  in this surface, so a bare hasScrollAction() matches two
 *  nodes; select the vertical scroller by its scroll-axis
 *  semantics property (the G18/G19 pattern; VM verification). */
private fun verticalScroller(): androidx.compose.ui.test.SemanticsMatcher =
    androidx.compose.ui.test.hasScrollAction() and
        androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange,
        )

class VU7ActivityStatsSleekTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    // ----- Activity fixture (the U11 shape, minimal) -----

    private val counterparty = "0x1234567890abcdef1234567890abcdef12345678"

    private fun todayAt(hour: Int): Long =
        LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()

    private val ethIn = HistoryItem(
        chainId = 1,
        hash = "0x" + "cc".repeat(32),
        timestampMillis = todayAt(12),
        direction = Direction.IN,
        counterparty = counterparty,
        valueRaw = "1200000000000000000",
        feeWei = null,
        status = "ok",
        method = null,
        isTokenTransfer = false,
        tokenContract = null,
        tokenSymbol = null,
        tokenDecimals = null,
        pending = false,
    )

    private val sections = listOf(
        ChainFeedSection(Chain.ETHEREUM, ChainLoadStatus.LOADED, listOf(ethIn)),
        ChainFeedSection(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE),
        ChainFeedSection(Chain.MANTLE, ChainLoadStatus.FAILED),
    )

    private fun feed(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.width(360.dp).height(780.dp)) {
                    ActivityFeedContent(
                        sections = sections,
                        prices = emptyMap(),
                        notes = emptyMap(),
                        onOpen = {},
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    fun activityNoticesAreOneChipLight() {
        feed()
        rule.waitForIdle()
        rule.onNode(verticalScroller())
            .performScrollToNode(hasTestTag("activity-notices"))
        rule.onNodeWithTag("activity-notices").assertIsDisplayed()
        rule.onNodeWithText("2 networks not fully loaded").assertIsDisplayed()
        // The stacked paragraphs are gone from the surface.
        assertEquals(
            0,
            rule.onAllNodesWithText("isn't available on this network yet", substring = true)
                .fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("couldn't load history", substring = true)
                .fetchSemanticsNodes().size,
        )
        save("vu7-activity-light.png")
    }

    @Test
    fun activityNoticesAreOneChipDark() {
        feed(dark = true)
        rule.waitForIdle()
        rule.onNode(verticalScroller())
            .performScrollToNode(hasTestTag("activity-notices"))
        rule.onNodeWithTag("activity-notices").assertIsDisplayed()
        save("vu7-activity-dark.png")
    }

    @Test
    fun activityNoticesSheetCarriesEveryLineVerbatim() {
        // The G3 pattern: the sheet's content pinned directly.
        val notices = listOf(
            ChainNotice(Chain.AVALANCHE, ChainLoadStatus.UNAVAILABLE),
            ChainNotice(Chain.MANTLE, ChainLoadStatus.FAILED),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 600.dp)) {
                    ActivityNoticesSheetContent(notices)
                }
            }
        }
        rule.onNodeWithTag("activity-notices-sheet").assertIsDisplayed()
        rule.onNodeWithText(ActivityFeed.noticeLine(notices[0])).assertIsDisplayed()
        rule.onNodeWithText(ActivityFeed.noticeLine(notices[1])).assertIsDisplayed()
        save("vu7-activity-notices-sheet.png")
    }

    // ----- Token-page stats fixture (the G11 shape) -----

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

    private fun statsPage(dark: Boolean = false) {
        val now = System.currentTimeMillis()
        val stats = fullStats(now)
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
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
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        marketUi = AssetMarketUi(
                            assetKey = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913",
                            stats = stats,
                            points = points,
                            range = ChartRange.H24,
                            loading = false,
                            statsOutcome = StatsOutcome.OK,
                            statsAtMillis = now,
                            chartAtMillis = now,
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun statsPoolContextIsAChipLight() {
        statsPage()
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("stats-pool-context"))
        rule.onNodeWithTag("stats-pool-context").assertIsDisplayed()
        // The chip carries the G11 string, unchanged.
        rule.onNodeWithText("USDC/WETH · uniswap · Base").assertIsDisplayed()
        save("vu7-token-stats-light.png")
    }

    @Test
    fun statsPoolContextIsAChipDark() {
        statsPage(dark = true)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("stats-pool-context"))
        rule.onNodeWithTag("stats-pool-context").assertIsDisplayed()
        save("vu7-token-stats-dark.png")
    }
}
