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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * UI2-12 (G7 amendment, Bawa-approved 7 Dec 2026)
 * verification drive for the Settings reveal site: scam
 * gate -> warning -> password -> phrase at stage 3. The
 * REVEAL tick itself is proven by the pinned JVM table
 * (HapticsMapTest) + the two-site grep audit — the
 * emulator cannot vibrate, so this drive proves the
 * reveal FLOW the tick rides on, and that a wrong
 * password still shows nothing. The onboarding site is
 * covered by RP1FBackupQuizHarnessTest /
 * RP1FCreateFlowRealAppTest in the same run.
 */
@OptIn(ExperimentalTestApi::class)
class UI212SettingsRevealTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    /** Types into the reveal password field: the text
     *  field placed immediately above the "Reveal phrase"
     *  button (the stage carries no field tag). */
    private fun inputRevealPassword(password: String) {
        rule.onNodeWithText("Reveal phrase").performScrollTo()
        rule.waitForIdle()
        val buttonBounds = rule.onNodeWithText("Reveal phrase")
            .fetchSemanticsNode().boundsInWindow
        val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
        val placed = fields.indices.filter { fields[it].boundsInWindow.height > 0 }
        val idx = placed.minByOrNull {
            abs(fields[it].boundsInWindow.bottom - buttonBounds.top)
        } ?: throw AssertionError("no placed text field near the Reveal phrase button")
        rule.onAllNodes(hasSetTextAction())[idx].performTextInput(password)
        rule.waitForIdle()
    }

    @Test
    fun settingsRevealFlowEndToEnd() {
        // Import the known test wallet.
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
        rule.waitForHomeTotal(30_000)

        // Into Security & privacy, down to the reveal.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("Defense System report", substring = true), 10_000,
        )
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Show recovery phrase"))
        rule.onNodeWithText("Show recovery phrase").performClick()

        // The scam gate stands in front of a first reveal.
        rule.waitUntilExactlyOneExists(hasText("Tick to continue"), 10_000)
        rule.onNodeWithTag("scam-gate-checkbox").performScrollTo()
        rule.onNodeWithTag("scam-gate-checkbox").performClick()
        rule.onNodeWithTag("scam-gate-confirm").performScrollTo()
        rule.onNodeWithTag("scam-gate-confirm").performClick()

        // The warning stage.
        rule.waitUntilExactlyOneExists(hasText("Understand & continue"), 10_000)
        rule.onNodeWithText("Understand & continue").performScrollTo()
        rule.onNodeWithText("Understand & continue").performClick()

        // The password stage: a wrong password shows
        // nothing and names the failure.
        rule.waitUntilExactlyOneExists(
            hasText("Enter your wallet password to reveal the phrase."), 10_000,
        )
        inputRevealPassword("wrong-password-9")
        rule.onNodeWithText("Reveal phrase").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("Wrong password — the phrase stays hidden."), 10_000,
        )
        assertTrue(
            "a wrong password must reveal nothing",
            rule.onAllNodesWithText("1. abandon", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )

        // The correct password reaches stage 3 — the
        // moment UI2-12's REVEAL tick fires.
        inputRevealPassword("test-password-1")
        rule.onNodeWithText("Reveal phrase").performClick()
        rule.waitUntilExactlyOneExists(hasText("Hide phrase"), 10_000)
        // Substring "1. abandon" also matches cells 11 and
        // 21 (the test phrase is abandon x23 + art), so
        // existence is a count check, not a singular assert.
        assertTrue(
            "the revealed grid must show the first word",
            rule.onAllNodesWithText("1. abandon", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        rule.onNodeWithText("24. art", substring = true).assertExists()
        save("ui212-settings-reveal-stage3.png")

        rule.onNodeWithText("Hide phrase").performScrollTo()
        rule.onNodeWithText("Hide phrase").performClick()
        rule.waitForIdle()
        assertTrue(
            "hiding must re-cover the phrase",
            rule.onAllNodesWithText("1. abandon", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}
