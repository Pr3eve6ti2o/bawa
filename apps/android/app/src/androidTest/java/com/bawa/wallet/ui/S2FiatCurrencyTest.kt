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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * S2 evidence: the real app, test wallet imported — pick INR in
 * Settings → Privacy and the portfolio total renders with ₹;
 * pick USD again and $ returns. The ₹ wait is generous: the rate
 * comes from the keyless FX endpoint in the background (the S2
 * fallback shows USD until a real rate exists — never a guessed
 * conversion — so the symbol only appears once the fetch lands).
 * The picker sits below the fold: scroll it into view before
 * clicking, per the S1 off-screen-tap lesson.
 */
@OptIn(ExperimentalTestApi::class)
class S2FiatCurrencyTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    /** Open the currency picker (scrolled into view first) and choose an option. */
    private fun selectCurrency(code: String) {
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // Settings is a hub now — the picker lives in the Currency
        // sub-screen, so the hub row opens first.
        // the external model integration (batch-2+3 review): the hub row no
        // longer carries a "Display currency" subtitle and the
        // sub-screen rows are code + symbol, so drive the picker
        // by its currency-<code> testTags instead of label text.
        rule.waitUntilExactlyOneExists(hasText("Currency"), 10_000)
        rule.onNodeWithText("Currency").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("currency-$code"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("currency-$code"))
        rule.onNodeWithTag("currency-$code").performClick()
    }

    @Test
    fun selectingInrConvertsThePortfolioAndUsdRestoresIt() {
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

        rule.waitForHomeTotal(20_000)

        // Settings -> pick INR.
        tapNav("Settings")
        selectCurrency("INR")

        // Portfolio: the hero total renders in rupees once the
        // rate lands (fallback keeps $ until then, by design).
        tapNav("Portfolio")
        rule.waitUntil(60_000) {
            rule.onAllNodes(hasText("₹", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(rule.onAllNodes(hasText("₹", substring = true)).fetchSemanticsNodes().isNotEmpty())
        save("s2-inr.png")

        // Back to USD: the rupee symbol is gone, dollars return.
        tapNav("Settings")
        selectCurrency("USD")
        tapNav("Portfolio")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasText("₹", substring = true)).fetchSemanticsNodes().isEmpty()
        }
        assertTrue(rule.onAllNodes(hasText("₹", substring = true)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText("$", substring = true)).fetchSemanticsNodes().isNotEmpty())
        save("s2-usd.png")
    }
}
