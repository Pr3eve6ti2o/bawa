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
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * S6 verification capture (real app): Settings → Security &
 * privacy → Device. On the test AVD the emulator finding
 * fires by design, so the headline is the WARN line and the
 * findings list names the emulator; the screenshot-
 * protection statement sits in the same section. The
 * capture frames the section for tourS6/.
 */
@OptIn(ExperimentalTestApi::class)
class S6DeviceTrustCaptureTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun importWallet() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(mnemonic)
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
    }

    @Test
    fun deviceSectionShowsTrustHeadlineAndFindings() {
        importWallet()
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Defense System report", substring = true), 10_000)

        rule.onNodeWithTag("device-trust-headline").performScrollTo()
        rule.onRoot().printToLog("S6TREE")
        // The AVD is an emulator: the WARN headline + the
        // emulator finding are the designed on-AVD verdict.
        rule.onNodeWithText(
            "Warning — check the findings below before you sign."
        ).assertExists()
        rule.onNodeWithText(
            "This device looks like an emulator, not physical hardware.",
            substring = true
        ).assertExists()
        save("s6-device-section.png")

        // Scroll the findings themselves into frame: the
        // emulator finding + the how-it-works line.
        // ADJ adaptation (recorded in
        // branches/ADJ-adjudications.md): QA-015 folded the
        // how-line behind the security-device-details
        // expander — expand it before the scroll. The
        // assertions below are unchanged.
        rule.onNodeWithTag("security-device-details").performScrollTo()
        rule.onNodeWithTag("security-device-details").performClick()
        rule.onNodeWithText(
            "Checks run on this device only",
            substring = true
        ).performScrollTo()
        save("s6-device-findings.png")
    }
}
