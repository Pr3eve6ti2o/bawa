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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
 * S1 evidence: the real app, test wallet imported — flip the
 * Settings switch and the portfolio's own-balance amounts become
 * ••••; flip it back and the amounts return. The hero total is
 * asserted (it renders even for an empty wallet: "—" becomes
 * "••••", which is the correct privacy behaviour — "—" would
 * itself reveal the wallet holds nothing).
 */
@OptIn(ExperimentalTestApi::class)
class S1HideBalancesTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    @Test
    fun toggleHidesAndRestoresBalances() {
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

        // Settings -> flip the switch on. The Privacy section sits
        // below the fold: scroll it into view first — a click on an
        // off-screen Switch is silently dropped.
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // Settings is a hub now — Hide balances lives in the
        // Security & privacy sub-screen.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Hide balances"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Hide balances"))
        rule.onNodeWithTag("privacy-hide-balances").performClick()
        rule.onNodeWithTag("privacy-hide-balances").assertIsOn()

        // Portfolio: the hero total is masked.
        tapNav("Portfolio")
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().isNotEmpty()
        }
        // The mask appears on the hero total AND every asset row,
        // so onNodeWithText would find several nodes — assert on
        // the first instead.
        assertTrue(rule.onAllNodesWithText("••••").fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodesWithText("••••")[0].assertIsDisplayed()
        save("s1-hidden.png")

        // Flip it back: the mask is gone and the amounts return.
        // (DU-4: the tab switch reset Settings to the hub, so the
        // sub-screen opens again first.)
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Hide balances"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Hide balances"))
        rule.onNodeWithTag("privacy-hide-balances").performClick()
        tapNav("Portfolio")
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(rule.onAllNodesWithText("••••").fetchSemanticsNodes().isEmpty())
        save("s1-shown.png")
    }
}
