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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * AUDF-D verification (AUD-102): changing the wallet password
 * from Settings requires the CURRENT password. A wrong current
 * password is refused with its message and changes nothing —
 * proven by unlocking with the original password afterwards;
 * the correct current password changes it — proven by the old
 * password failing and the new one unlocking after a lock.
 */
@OptIn(ExperimentalTestApi::class)
class AUDFChangePasswordTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    /** "Change password" labels both the section and its
     *  button; the button is the lower of the two nodes. The
     *  button sits below the fold after the fields, so scroll
     *  the following section into view first — a click on an
     *  off-screen node is silently dropped. */
    private fun tapChangePasswordButton() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Recovery phrase"))
        val nodes = rule.onAllNodesWithText("Change password").fetchSemanticsNodes()
        val idx = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Change password")[idx].performClick()
    }

    /** Back from a sub-screen to the hub: the Back row sits at
     *  the top of the scrolled column, so scroll it into view
     *  before clicking (an off-screen click is dropped). */
    private fun backToHub() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("← Back"))
        rule.onNodeWithText("← Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Lock wallet now"), 10_000)
    }

    /** Locks from the hub (call only while the hub is showing). */
    private fun lockWalletNow() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Lock wallet now"))
        rule.onNodeWithText("Lock wallet now").performClick()
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 10_000)
    }

    @Test
    fun changePasswordRequiresTheCurrentPassword() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val importFields = rule.onAllNodes(hasSetTextAction())
        importFields[0].performTextInput("test-password-1")
        importFields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)

        // Settings → Security & privacy → Change password section.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Current password"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Current password"))
        // At rest the section's two fields are the screen's only
        // text fields, in order: current, then new.
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("wrong-current-1")
        fields[1].performTextInput("new-password-2")
        tapChangePasswordButton()
        rule.waitUntilExactlyOneExists(
            hasText("Current password is wrong — password not changed."), 15_000,
        )

        // Nothing changed: the original password still unlocks.
        backToHub()
        lockWalletNow()
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(20_000)

        // The correct current password changes it.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Current password"), 10_000)
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Current password"))
        val fields2 = rule.onAllNodes(hasSetTextAction())
        fields2[0].performTextInput("test-password-1")
        fields2[1].performTextInput("new-password-2")
        tapChangePasswordButton()
        rule.waitUntilExactlyOneExists(hasText("Password changed."), 15_000)

        // Old password now fails; the new one unlocks.
        backToHub()
        lockWalletNow()
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("(1 of 5 attempts before a short pause)", substring = true), 15_000,
        )
        rule.onNode(hasSetTextAction()).performTextInput("new-password-2")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(20_000)
    }
}
