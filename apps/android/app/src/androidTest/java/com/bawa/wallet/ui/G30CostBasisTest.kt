package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.accounting.CoverageState
import com.bawa.wallet.accounting.PoolReport
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.market.ChartRange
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
 * G30: the token page's cost-basis block — a figure only ever
 * renders with its §6 coverage label + detail attached; PARTIAL
 * names the floored known fraction; NONE and NO_SOURCE render
 * their sentences in the figure's place; S1 masks the block
 * whole. Fixtures are PoolReports built directly (the content
 * composable stays fixture-pure, the G12 pattern).
 */
class G30CostBasisTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun report(
        state: CoverageState,
        known: Long,
        balance: Long,
        gain: String?,
    ) = PoolReport(
        account = "0xabc", assetKey = "8453:0x4200000000000000000000000000000000000006",
        balanceRaw = BigInteger.valueOf(balance),
        knownQtyRaw = BigInteger.valueOf(known),
        unknownQtyRaw = BigInteger.valueOf(balance - known),
        unexplainedRaw = BigInteger.ZERO,
        unrealisedGainUsd = gain?.let { BigDecimal(it) },
        currentPriceUsd = BigDecimal("2500"),
        unrealisedCoverage = state,
        realisedCoverage = state,
        realisedGainUsd = null,
        unrecordedDisposals = 0,
        historyReadBackToMillis = null,
    )

    private fun asset() = AssetRow(
        chain = Chain.BASE, token = null,
        symbol = "ETH", name = "Ethereum", contract = null,
        rawBalance = BigInteger("2000000000000000000"), decimals = 18,
        usdPrice = BigDecimal("2500"), usdValue = BigDecimal("5000"),
    )

    private fun page(pnl: TokenPnlUi?, hide: Boolean = false) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    AssetDetailContent(
                        asset = asset(),
                        history = emptyList(),
                        hideBalances = hide,
                        stats = null,
                        points = emptyList(),
                        portfolioTotalUsd = BigDecimal("5000"),
                        range = ChartRange.H24,
                        loading = false,
                        onRange = {},
                        onBack = {},
                        onSend = {},
                        onReceive = {},
                        tokenPnl = pnl,
                    )
                }
            }
        }
    }

    private fun pnl(state: CoverageState, known: Long, balance: Long, gain: String?) =
        TokenPnlUi("8453:native", loading = false, report = report(state, known, balance, gain))

    @Test
    fun fullHistoryFigureRendersWithItsCoverageAttached() {
        page(pnl(CoverageState.FULL, known = 2, balance = 2, gain = "1000"))
        rule.onNodeWithTag("token-pnl-block").assertIsDisplayed()
        rule.onNodeWithText("Unrealised gain").assertIsDisplayed()
        rule.onNodeWithText("+$1000.00").assertIsDisplayed()
        rule.onNodeWithText("Cost basis · full history").assertIsDisplayed()
        rule.onNodeWithText(
            "From every recorded transaction for this asset on this device."
        ).assertIsDisplayed()
        save("g30-pnl-full.png")
    }

    @Test
    fun partialNamesTheKnownFraction() {
        page(pnl(CoverageState.PARTIAL, known = 1, balance = 3, gain = "100"))
        rule.onNodeWithText("Cost basis · partial").assertIsDisplayed()
        rule.onNodeWithText(
            "Gain is shown only for the 33% of this holding whose purchase price is known. " +
                "The rest arrived without a recorded price — deposits from elsewhere, or history from before this wallet could see it."
        ).assertIsDisplayed()
        save("g30-pnl-partial.png")
    }

    @Test
    fun noneRendersTheSentenceAndNoFigure() {
        page(pnl(CoverageState.NONE, known = 0, balance = 2, gain = null))
        rule.onNodeWithText(
            "Cost basis isn't known for this asset yet — it builds from transactions this wallet records, and from history it can read."
        ).assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("Unrealised gain").fetchSemanticsNodes().size,
        )
        save("g30-pnl-none.png")
    }

    @Test
    fun noSourceRendersItsSentence() {
        page(pnl(CoverageState.NO_SOURCE, known = 0, balance = 2, gain = null))
        rule.onNodeWithText(
            "This network's history can't be read by this wallet, so cost basis isn't tracked for it."
        ).assertIsDisplayed()
        save("g30-pnl-no-source.png")
    }

    @Test
    fun hideBalancesMasksTheWholeBlock() {
        page(pnl(CoverageState.FULL, known = 2, balance = 2, gain = "1000"), hide = true)
        rule.onNodeWithTag("token-pnl-block").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("+$1000.00").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("Cost basis · full history").fetchSemanticsNodes().size,
        )
        save("g30-pnl-masked.png")
    }

    @Test
    fun noReportYetRendersNoBlock() {
        page(null)
        assertEquals(
            0,
            rule.onAllNodesWithText("Unrealised gain").fetchSemanticsNodes().size,
        )
    }
}
