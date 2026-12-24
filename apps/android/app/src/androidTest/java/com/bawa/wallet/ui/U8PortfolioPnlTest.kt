package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.bawa.wallet.data.PortfolioSnapshotPolicy
import com.bawa.wallet.ui.screens.PortfolioPnlLine
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

/**
 * U8 evidence: the hero P&L line — (a) with a seeded baseline a
 * day old, the line shows the exact signed figure the policy
 * computes; (b) with no qualifying baseline it shows the
 * collecting message and no number at all; (c) under S1
 * hide-balances the whole line is the mask. Deterministic
 * fixture states in the S8 harness pattern.
 */
@OptIn(ExperimentalTestApi::class)
class U8PortfolioPnlTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Baseline $2,000 a day ago, current $2,130.49 -> +$130.49 (+6.52%). */
    private fun readyState(): PortfolioSnapshotPolicy.State {
        val now = System.currentTimeMillis()
        val baseline = PortfolioSnapshotPolicy.SnapshotPoint(
            now - 24L * 60 * 60 * 1000, BigDecimal("2000"),
        )
        return PortfolioSnapshotPolicy.State.Ready(
            figure = PortfolioSnapshotPolicy.figure(BigDecimal("2130.49"), baseline),
            window = PortfolioSnapshotPolicy.windowFor(baseline.tsMillis, now),
            baselineTsMillis = baseline.tsMillis,
        )
    }

    @Test
    fun readyLineShowsSignedFigure() {
        rule.setContent {
            BawaWalletTheme {
                // The hero's own shape: gradient card, total, line.
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(BrandColors.HeroStart, BrandColors.HeroEnd),
                            ),
                        )
                        .padding(20.dp),
                ) {
                    Column {
                        Text(
                            "Total balance",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                        Text(
                            "$2,130.49",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                        )
                        PortfolioPnlLine(
                            state = readyState(),
                            hideBalances = false,
                            fiatDisplay = FiatDisplay.USD_ONLY,
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("+$130.49 (+6.52%)").assertExists()
        rule.onNodeWithText("24h").assertExists()
        save("u8-portfolio-pnl.png")
    }

    @Test
    fun collectingLineShowsNothingAndNoNumber() {
        // MK-1 adaptation (recorded in branches/MK-1-craft-small.md):
        // the Collecting state renders NOTHING in the hero now —
        // the brief's "the no-baseline P&L state renders nothing
        // in the hero rather than a sentence". The explanation
        // lives in the Data-details sheet's "Value change"
        // section. The no-figure assertions below are unchanged.
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    PortfolioPnlLine(
                        state = PortfolioSnapshotPolicy.State.Collecting,
                        hideBalances = false,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                    )
                }
            }
        }
        rule.onNodeWithText("Change tracking starts after your first day").assertDoesNotExist()
        // No figure of any kind: no percent, no currency amount.
        assertEquals(
            0,
            rule.onAllNodes(hasText("%", substring = true)).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodes(hasText("$", substring = true)).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun maskedLineShowsOnlyTheMask() {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    PortfolioPnlLine(
                        state = readyState(),
                        hideBalances = true,
                        fiatDisplay = FiatDisplay.USD_ONLY,
                    )
                }
            }
        }
        rule.onNodeWithText(BalancePrivacy.MASK).assertExists()
        assertEquals(
            0,
            rule.onAllNodes(hasText("$", substring = true)).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodes(hasText("%", substring = true)).fetchSemanticsNodes().size,
        )
    }
}
