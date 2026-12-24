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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.bawa.wallet.MainActivity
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
 * U9 removal regression (3 Dec 2026): Bawa directed the
 * home portfolio chart — the whole block: chart, its 24H/7D/30D
 * range control and the fixed-height slot — off the Portfolio
 * home screen ("Remove that: 24hr/7 day/30 day from there.").
 * This class replaces U9PortfolioChartTest (which rendered the
 * removed PortfolioChartSection and can no longer compile).
 *
 * The real app flow: a freshly imported wallet lands on the
 * home screen in U8's Collecting state. Before the removal the
 * collecting sentence appeared TWICE — once in the hero's P&L
 * line, once in the chart section under it — and the 24H/7D/30D
 * control sat under the hero. After the removal: the sentence
 * appeared exactly once (the hero's line, proving U8 still
 * renders) and no range label exists anywhere on the home screen.
 *
 * MK-1 adaptation (recorded in branches/MK-1-craft-small.md):
 * the Collecting state now renders NOTHING in the hero (the
 * sentence moved to the Data-details sheet's "Value change"
 * section), so the count below is now ZERO — the assertion's
 * subject changed by the brief, not by weakening: this class
 * still proves no chart range control exists on Home, and the
 * loaded sentinel is the hero caption it already waits for.
 */
@OptIn(ExperimentalTestApi::class)
class U9HomeChartRemovedTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun countExact(text: String): Int =
        rule.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun homeHasNoChartRangeControlAndNoCollectingSentence() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()

        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()

        // The home screen.
        rule.waitForHomeTotal(30_000)
        // MK-1: U8's line reaches its Collecting state on a fresh
        // wallet and renders nothing — give the first refresh the
        // same settle window the old sentinel wait provided.
        Thread.sleep(1_500)

        // The collecting sentence appears NOWHERE on Home (it
        // lives in the Data-details sheet now).
        assertEquals(
            0,
            countExact("Change tracking starts after your first day"),
        )
        // No home chart range control anywhere on the screen.
        assertEquals(0, countExact("24H"))
        assertEquals(0, countExact("7D"))
        assertEquals(0, countExact("30D"))
        // The Assets segment sits under the hero as before.
        rule.onNodeWithText("Assets").assertExists()
        save("u9-home-no-chart.png")
    }
}

/**
 * The Ready half of the removal regression, in the U8 harness
 * pattern: the hero composition (gradient card, total, P&L
 * line) with a seeded Ready state still shows the exact signed
 * figure — and the composition carries no 24H/7D/30D range
 * control. (The Ready figure itself is also pinned by
 * U8PortfolioPnlTest, which is untouched.)
 */
@OptIn(ExperimentalTestApi::class)
class U9HomeHeroPnlReadyTest {

    @get:Rule
    val rule = createComposeRule()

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
    fun heroPnlLineReadyRendersWithoutRangeControl() {
        rule.setContent {
            BawaWalletTheme {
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
        // U8's Ready line: the signed figure + its "24h" window
        // label (lowercase h — the P&L line's own wording).
        rule.onNodeWithText("+$130.49 (+6.52%)").assertExists()
        rule.onNodeWithText("24h").assertExists()
        // The removed range control's labels (uppercase) are absent.
        assertEquals(
            0,
            rule.onAllNodesWithText("24H").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("7D").fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            rule.onAllNodesWithText("30D").fetchSemanticsNodes().size,
        )
    }
}
