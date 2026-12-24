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

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * AUDF-D verification (AUD-083): a bottom-tab tap must reset
 * the overlays that take destination priority. Before the fix,
 * opening Accounts from the portfolio chip and then tapping a
 * tab appeared to do nothing — the Accounts overlay stayed on
 * top because the tab's onClick never cleared it (nor
 * Approvals / Activity). This drives the
 * Accounts case end to end: chip → Accounts overlay → Send
 * tab → the overlay is gone and the Send destination (the
 * first-use scam gate on a fresh wallet) is what shows.
 */
@OptIn(ExperimentalTestApi::class)
class AUDFTabResetTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    @Test
    fun tabTapDismissesTheAccountsOverlay() {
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

        // Open the Accounts overlay from the portfolio chip.
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasText("Accounts"), 10_000)

        // Tap the Send tab: the overlay must clear and the tab
        // destination must take over.
        tapNav("Send")
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Accounts").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(
            "Send destination (first-use scam gate) must be showing",
            rule.onAllNodes(hasTestTag("scam-gate-confirm")).fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
