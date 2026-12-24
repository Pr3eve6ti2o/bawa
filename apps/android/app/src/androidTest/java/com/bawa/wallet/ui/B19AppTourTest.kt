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
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * B19 evidence: the REAL app, full screen — import the standard test
 * mnemonic, then capture the portfolio (with the B19 icon nav bar),
 * Settings with the Defense System section, and the first-send scam
 * gate as it actually appears in the running app.
 */
@OptIn(ExperimentalTestApi::class)
class B19AppTourTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** The bottom-nav item is the lowest node carrying the tab's label. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    @Test
    fun tourTheRealApp() {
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

        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
        rule.waitForIdle()
        // LAUNCH: let balances/prices settle so the
        // capture is a loaded Home, not skeletons.
        Thread.sleep(12_000)
        rule.waitForIdle()
        save("b19-app-portfolio.png")

        // LAUNCH: nav is Home/Send/Swap/Browser/More;
        // Settings lives behind More.
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
        rule.onNodeWithTag("more-settings").performScrollTo().performClick()
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // the Defense System report row lives in the hub's
        // Security & privacy sub-screen now.
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Safety report"), 10_000)
        rule.onNodeWithText("Safety report").performScrollTo()
        rule.waitForIdle()
        save("b19-app-defense.png")

        tapNav("Send")
        // First send ever: the B17 scam gate fills the screen.
        rule.waitUntilExactlyOneExists(hasText("Before your first send"), 15_000)
        rule.waitForIdle()
        save("b19-app-send-gate.png")
        rule.onNodeWithTag("scam-gate-checkbox").performClick()
        rule.onNodeWithText("Confirm & Finish").performClick()
        rule.waitForIdle()
        save("b19-app-send.png")
    }
}
