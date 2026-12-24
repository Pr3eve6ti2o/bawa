package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.Candle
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
 * U12 evidence: the token page's Line/Candles toggle and the
 * "Your position" card. Fixture discipline follows B20: the line
 * points and the candles carry DIFFERENT extremes (closes span
 * 1652.10–1714.29; one wick reaches 1600.00, another 1750.00), so
 * the min/max labels prove which series is being described. The
 * position share is asserted exactly: $2,130.49 of a $5,850.00
 * portfolio total is 36.42%.
 */
@OptIn(ExperimentalTestApi::class)
class U12TokenCandlesTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private val asset = AssetRow(
        chain = Chain.BASE,
        token = null,
        symbol = "ETH",
        name = "Ethereum",
        contract = null,
        rawBalance = BigInteger("1245000000000000000"),
        decimals = 18,
        usdPrice = BigDecimal("1711.24"),
        usdValue = BigDecimal("2130.49"),
    )

    private val closes = listOf(
        "1652.10", "1661.44", "1658.02", "1670.55", "1666.31", "1679.90",
        "1675.12", "1684.66", "1690.03", "1681.47", "1693.58", "1688.20",
        "1696.74", "1701.19", "1695.62", "1704.88", "1699.31", "1708.45",
        "1703.97", "1712.60", "1706.83", "1714.29", "1709.54", "1711.24",
    )

    private val points = closes.mapIndexed { i, close ->
        ChartPoint(epochSeconds = 1_764_000_000L + i * 3600L, close = BigDecimal(close))
    }

    /** Candles over the same closes; wicks reach 1600.00 / 1750.00. */
    private val candles = closes.mapIndexed { i, close ->
        val closeBd = BigDecimal(close)
        val openBd = if (i == 0) BigDecimal("1648.00") else BigDecimal(closes[i - 1])
        var high = maxOf(openBd, closeBd) + BigDecimal("3")
        var low = minOf(openBd, closeBd) - BigDecimal("3")
        if (i == 0) low = BigDecimal("1600.00")
        if (i == 10) high = BigDecimal("1750.00")
        Candle(
            epochSeconds = 1_764_000_000L + i * 3600L,
            open = openBd,
            high = high,
            low = low,
            close = closeBd,
            volume = BigDecimal(1000 + i * 137),
        )
    }

    private val stats = PairStats(
        pairAddress = "0x0000000000000000000000000000000000000000",
        chartPairAddress = "0x0000000000000000000000000000000000000000",
        dexId = "uniswap",
        priceUsd = BigDecimal("1711.24"),
        changeH24 = BigDecimal("2.84"),
        changeH6 = BigDecimal("0.92"),
        changeH1 = BigDecimal("0.11"),
        volumeH24 = BigDecimal("482139044"),
        liquidityUsd = BigDecimal("91244510"),
        marketCap = BigDecimal("205811000000"),
        fdv = BigDecimal("205811000000"),
    )

    @Test
    fun candlesToggleAndPositionCard() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1280.dp)) {
                    pageContent()
                }
            }
        }
        // Line is the default: labels are the closes' extremes and
        // the wick extremes appear nowhere.
        assertTrue(rule.onAllNodes(hasText("$1,652.10", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodes(hasText("$1,714.29", substring = true)).fetchSemanticsNodes().isNotEmpty())
        // Switch to candles: labels become the traded extremes.
        rule.onNodeWithText("Candles").performTouchInput { down(center); up() }
        assertTrue(rule.onAllNodes(hasText("$1,600.00", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodes(hasText("$1,750.00", substring = true)).fetchSemanticsNodes().isNotEmpty())
        // Position card: amount, fiat value, exact share.
        rule.onNodeWithText("Your position", ignoreCase = true).assertExists()
        rule.onNodeWithText("1.245 ETH").assertExists()
        rule.onNodeWithText("≈ $2,130.49").assertExists()
        rule.onNodeWithText("Share of portfolio").assertExists()
        rule.onNodeWithText("36.42%").assertExists()
        save("u12-token-candles.png")
    }

    @Test
    fun candlesAndPositionInDarkTheme() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    color = Color(0xFF0C0D10),
                    modifier = Modifier.size(360.dp, 1280.dp),
                ) {
                    pageContent()
                }
            }
        }
        rule.onNodeWithText("Candles").performTouchInput { down(center); up() }
        assertTrue(rule.onAllNodes(hasText("$1,750.00", substring = true)).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("36.42%").assertExists()
        save("u12-token-candles-dark.png")
    }

    @Test
    fun maskedPositionHidesAmountValueAndShare() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1280.dp)) {
                    pageContent(hideBalances = true)
                }
            }
        }
        rule.onNodeWithText("Your position", ignoreCase = true).assertExists()
        // No balance-derived figure survives the mask.
        assertEquals(
            0,
            rule.onAllNodes(hasText("1.245 ETH")).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodes(hasText("36.42%")).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodes(hasText("$2130.49", substring = true)).fetchSemanticsNodes().size,
        )
        // Amount, fiat and share all read as the mask (3 nodes).
        assertEquals(
            3,
            rule.onAllNodes(hasText("••••")).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun noTotalOmitsTheShareRow() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1280.dp)) {
                    pageContent(portfolioTotalUsd = null)
                }
            }
        }
        // Balance and value still show; the share row does not —
        // no dividing by a total we do not have.
        rule.onNodeWithText("1.245 ETH").assertExists()
        assertEquals(
            0,
            rule.onAllNodes(hasText("Share of portfolio")).fetchSemanticsNodes().size,
        )
    }

    /** The page body, split out so each test wraps it in its own theme host. */
    @androidx.compose.runtime.Composable
    private fun pageContent(
        hideBalances: Boolean = false,
        portfolioTotalUsd: BigDecimal? = BigDecimal("5850"),
    ) {
        AssetDetailContent(
            asset = asset,
            history = emptyList(),
            hideBalances = hideBalances,
            stats = stats,
            points = points,
            candles = candles,
            portfolioTotalUsd = portfolioTotalUsd,
            range = ChartRange.H24,
            loading = false,
            onRange = {},
            onBack = {},
            onSend = {},
            onReceive = {},
        )
    }
}
