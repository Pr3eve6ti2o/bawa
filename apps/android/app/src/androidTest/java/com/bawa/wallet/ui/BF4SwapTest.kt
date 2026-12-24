package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.HouseDetailsExpander
import com.bawa.wallet.ui.screens.SwapQuoteBanners
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.screens.SwapQuoteDetails
import com.bawa.wallet.ui.screens.SwapQuoteFreshnessPill
import com.bawa.wallet.ui.screens.SwapQuoteMinReceived
import com.bawa.wallet.ui.screens.SwapQuoteReceiveLine
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * BF4: the swap quote's surface is the minimum-received
 * block + the freshness status line (the receive figure is
 * the panel headline above it in the real screen). The
 * DU-6 summary line is retired — its rate and fee figures
 * are the details' own rate and net lines — and every other
 * quote row folds into the swap-quote-details expander.
 * SwapQuoteContent's hosts (the B15/B17/B18 fixtures)
 * compose exactly as before: the same pieces render IN
 * PLACE via SwapQuoteDetails' defaults — the host has no
 * expander; the expander is the swap screen's own
 * composition (modelled by quoteRegion above).
 */
class BF4SwapTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    /** The exact quote-region composition SwapScreen renders. */
    private fun quoteRegion(dark: Boolean = false) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SwapQuoteBanners(
                            impactText = "Price impact 6.0% — you'll lose ~$12.00 versus the market rate.",
                            impactLevel = ImpactLevel.WARN,
                            ceilingText = null,
                            feeShareText = null,
                            severeAck = false,
                            onSevereAck = {},
                        )
                        SwapQuoteMinReceived("2,029.90 USDC")
                        SwapQuoteFreshnessPill("Quote fresh for 0:24")
                        HouseDetailsExpander(testTag = "swap-quote-details") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SwapQuoteReceiveLine("You receive ≈ 2,040.12 USDC")
                                SwapQuoteDetails(
                                    minReceivedText = "2,029.90 USDC",
                                    rateText = "1 ETH ≈ 2,040.12 USDC",
                                    toolText = "Route: LI.FI · Target: 0x1231DEB6f5… (policy-checked)",
                                    routeText = null,
                                    feeLines = emptyList(),
                                    netText = "Net after network fee ≈ $2,038.90 · fee ≈ $1.20",
                                    approvalText = "Approval: LI.FI Diamond — known spender · exact 1 ETH — never unlimited",
                                    slippageText = "Slippage tolerance: Auto (0.5%)",
                                    defenseText = "Defense System: calldata verification on",
                                    freshnessText = "Quote fresh for 0:24",
                                    includeMinReceived = false,
                                    includeFreshness = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun quoteSurfaceIsMinimumPlusFreshnessLight() {
        quoteRegion()
        rule.onNodeWithText(
            "Price impact 6.0% — you'll lose ~$12.00 versus the market rate.",
        ).assertIsDisplayed()
        rule.onNodeWithText(
            "Minimum received",
            substring = true,
            ignoreCase = true,
        ).assertIsDisplayed()
        rule.onNodeWithText("2,029.90 USDC").assertIsDisplayed()
        rule.onNodeWithText("Quote fresh for 0:24").assertIsDisplayed()
        // The retired summary line and every folded row are
        // off the surface.
        listOf(
            "1 ETH ≈ 2,040.12 USDC · Fee ≈ $1.20",
            "You receive ≈ 2,040.12 USDC",
            "1 ETH ≈ 2,040.12 USDC",
            "Net after network fee ≈ $2,038.90 · fee ≈ $1.20",
            "Slippage tolerance: Auto (0.5%)",
        ).forEach { folded ->
            assertEquals(
                0,
                rule.onAllNodesWithText(folded).fetchSemanticsNodes().size,
            )
        }
        save("bf4-swap-quote-light.png")
        // One tap: every row verbatim, the minimum exactly
        // once (it is not duplicated inside the expander).
        rule.onNodeWithTag("swap-quote-details").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("You receive ≈ 2,040.12 USDC").assertIsDisplayed()
        rule.onNodeWithText("1 ETH ≈ 2,040.12 USDC").assertIsDisplayed()
        rule.onNodeWithText(
            "Net after network fee ≈ $2,038.90 · fee ≈ $1.20",
        ).assertIsDisplayed()
        assertEquals(
            1,
            rule.onAllNodesWithText("2,029.90 USDC").fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            rule.onAllNodesWithText("Quote fresh for 0:24").fetchSemanticsNodes().size,
        )
        save("bf4-swap-quote-open-light.png")
    }

    @Test
    fun quoteSurfaceIsMinimumPlusFreshnessDark() {
        quoteRegion(dark = true)
        rule.onNodeWithText("2,029.90 USDC").assertIsDisplayed()
        rule.onNodeWithText("Quote fresh for 0:24").assertIsDisplayed()
        save("bf4-swap-quote-dark.png")
    }

    @Test
    fun quoteContentHostsComposeAsBefore() {
        // SwapQuoteContent (the B15/B17/B18 fixture host)
        // composes its details IN PLACE — it has no
        // expander (that is the swap screen's own
        // composition). Via SwapQuoteDetails' defaults the
        // minimum + freshness render in place, displayed
        // immediately, exactly once each — byte-identical
        // host behaviour, as B15/B18's own tests assert.
        // (VM verification fix: the first draft wrongly
        // expected an expander inside the host; recorded
        // in BF4's branch file.)
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1400.dp)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SwapQuoteContent(
                            minReceivedText = "2,029.90 USDC",
                            receiveText = "You receive ≈ 2,040.12 USDC",
                            rateText = "1 ETH ≈ 2,040.12 USDC",
                            toolText = "Route: LI.FI · Target: 0x1231DEB6f5… (policy-checked)",
                            netText = "Net after network fee ≈ $2,038.90 · fee ≈ $1.20",
                            impactText = null,
                            impactLevel = ImpactLevel.NONE,
                            approvalText = null,
                            freshnessText = "Quote fresh for 0:24",
                            severeAck = false,
                            onSevereAck = {},
                        )
                    }
                }
            }
        }
        // In place, displayed with no tap, exactly once
        // each — and no expander node exists in the host.
        rule.onNodeWithText("2,029.90 USDC").assertIsDisplayed()
        rule.onNodeWithText("Quote fresh for 0:24").assertIsDisplayed()
        rule.onNodeWithText("You receive ≈ 2,040.12 USDC").assertIsDisplayed()
        rule.onNodeWithText("1 ETH ≈ 2,040.12 USDC").assertIsDisplayed()
        assertEquals(
            1,
            rule.onAllNodesWithText("2,029.90 USDC").fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            rule.onAllNodesWithText("Quote fresh for 0:24").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithTag("swap-quote-details").fetchSemanticsNodes().size,
        )
    }
}
