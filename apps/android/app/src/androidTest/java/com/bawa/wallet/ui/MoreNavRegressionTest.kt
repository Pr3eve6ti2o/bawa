package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * a vault-less Welcome start (run after `pm clear`); it
 * imports the public test mnemonic, then drives the real
 * bottom nav. Running it after a class that leaves a vault
 * fails at the first wait, by design.
 */

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * BATCH8 CRASH regression (HIGH, deterministic on 0.10.13):
 * tapping More killed the app — FlowRow queried intrinsic
 * measurements of weighted HouseQuickAction cells whose
 * root is BoxWithConstraints (SubcomposeLayout), throwing
 * IllegalStateException on first composition of More.
 * Existing tours reached More through harness states and
 * were not re-run against the VA-17 layout, so it shipped.
 *
 * This drive uses the real bottom nav exactly as a user
 * does: import, then tap every nav item including More,
 * asserting More composes (screen + all three quick
 * actions) and the app survives back to Home. A crash in
 * composition fails the wait, not a silent pass.
 */
@OptIn(ExperimentalTestApi::class)
class MoreNavRegressionTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun importWallet() {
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
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 20_000)
    }

    @Test
    fun tappingEveryNavIncludingMoreDoesNotCrash() {
        importWallet()
        // Every bottom-nav destination, real taps, in order.
        for (tag in listOf("nav-send", "nav-swap", "nav-browser")) {
            rule.onNodeWithTag(tag).performClick()
            Thread.sleep(1_500)
            // Nav stays mounted on every destination.
            rule.onNodeWithTag("nav-more").assertIsDisplayed()
        }
        // The crash leg: More must compose, quick actions
        // included (the FlowRow that used to throw).
        rule.onNodeWithTag("nav-more").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-screen"), 10_000)
        rule.onNodeWithTag("more-quick-actions").assertIsDisplayed()
        rule.onNodeWithTag("more-receive").assertIsDisplayed()
        rule.onNodeWithTag("more-scan").assertIsDisplayed()
        rule.onNodeWithTag("more-activity").assertIsDisplayed()
        rule.onNodeWithTag("more-settings").assertIsDisplayed()
        // And back Home: process alive, nav still works.
        rule.onNodeWithTag("nav-home").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 10_000)
        // Second More visit (recomposition path) also safe.
        rule.onNodeWithTag("nav-more").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("more-screen"), 10_000)
        rule.onNodeWithTag("more-receive").assertIsDisplayed()
    }
}
