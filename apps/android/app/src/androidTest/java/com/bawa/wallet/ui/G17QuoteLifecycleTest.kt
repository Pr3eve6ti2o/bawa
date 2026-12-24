package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.swap.QuoteFieldDiff
import com.bawa.wallet.ui.screens.QuoteDiffCard
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G17: the quote lifecycle surfaces — the worse-re-quote diff
 * card (old → new, explicit accept only) and the reordered
 * quote card (receive headline first, price impact attached
 * to it, slippage line present, "Minimum received" closing
 * the card immediately above the Confirm CTA).
 */
class G17QuoteLifecycleTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        // A ModalBottomSheet/dialog adds a second root; the
        // topmost root is the popup (sheet/dialog) surface.
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun diffCardShowsOldToNewAndCallbacks() {
        var accepted = false
        var kept = false
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 780.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        QuoteDiffCard(
                            diffs = listOf(
                                QuoteFieldDiff("You receive", "≈ 2,040.12 USDC", "≈ 2,011.40 USDC"),
                                QuoteFieldDiff("Minimum received", "2,029.90 USDC", "2,001.30 USDC"),
                                QuoteFieldDiff("Fees", "≈ $1.20", "≈ $2.85"),
                            ),
                            onAccept = { accepted = true },
                            onKeep = { kept = true },
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("New quote is worse.").assertIsDisplayed()
        rule.onNodeWithText("≈ 2,040.12 USDC → ≈ 2,011.40 USDC").assertExists()
        rule.onNodeWithText("Fees").assertExists()
        save("g17-diff-card.png")
        rule.onNodeWithTag("swap-diff-accept").performClick()
        assertTrue(accepted)
        rule.onNodeWithTag("swap-diff-keep").performClick()
        assertTrue(kept)
    }

    @Test
    fun quoteCardOrdersReceiveFirstAndMinimumLast() {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SwapQuoteContent(
                            minReceivedText = "2,029.90 USDC",
                            receiveText = "You receive ≈ 2,040.12 USDC",
                            rateText = "1 ETH ≈ 2,040.12 USDC",
                            toolText = "Route: LI.FI · Target: 0x1231DEB6f5… (policy-checked)",
                            netText = "Net after network fee ≈ $2,038.90 · fee ≈ $1.20",
                            impactText = null,
                            impactLevel = ImpactLevel.NONE,
                            approvalText = "Approval: LI.FI Diamond — known spender · exact 1 ETH — never unlimited",
                            freshnessText = "Quote fresh for 0:24",
                            severeAck = false,
                            onSevereAck = {},
                            slippageText = "Slippage tolerance: Auto (0.5%)",
                        )
                    }
                }
            }
        }
        val receiveTop = rule.onNodeWithText("You receive ≈ 2,040.12 USDC")
            .fetchSemanticsNode().boundsInWindow.top
        val minTop = rule.onNodeWithText("Minimum received", substring = true, ignoreCase = true)
            .fetchSemanticsNode().boundsInWindow.top
        val minFigureTop = rule.onNodeWithText("2,029.90 USDC").fetchSemanticsNode().boundsInWindow.top
        assertTrue("receive headline above minimum block", receiveTop < minTop)
        assertTrue("minimum figure below its label", minTop < minFigureTop)
        rule.onNodeWithText("Slippage tolerance: Auto (0.5%)").assertExists()
        save("g17-quote-card.png")
    }

    @Test
    fun quoteCardDarkCapture() {
        rule.setContent {
            androidx.compose.material3.MaterialTheme(
                colorScheme = androidx.compose.material3.darkColorScheme(),
            ) {
                Surface(modifier = Modifier.size(360.dp, 1200.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SwapQuoteContent(
                            minReceivedText = "2,029.90 USDC",
                            receiveText = "You receive ≈ 2,040.12 USDC",
                            rateText = "1 ETH ≈ 2,040.12 USDC",
                            toolText = "Route: LI.FI · Target: 0x1231DEB6f5… (policy-checked)",
                            netText = null,
                            impactText = "Price impact 6.0% — you'll lose ~$12.00 versus the market rate.",
                            impactLevel = ImpactLevel.WARN,
                            approvalText = null,
                            freshnessText = "Quote fresh for 0:24",
                            severeAck = false,
                            onSevereAck = {},
                            slippageText = "Slippage tolerance: 1% (custom)",
                        )
                    }
                }
            }
        }
        save("g17-quote-card-dark.png")
    }
}
