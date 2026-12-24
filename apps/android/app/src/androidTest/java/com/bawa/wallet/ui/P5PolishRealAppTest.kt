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
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * P5 (real app) — closing-critique F1: SectionLabel renders
 * the call site's own casing. The pins are exact-case on
 * purpose: before this batch the component forced ALL-CAPS,
 * so the sentence-case node did not exist and the caps node
 * did; both directions are asserted, in the Settings Defense
 * section and on the Defense report's group labels, in light
 * and in dark (dark via the app's own appearance picker,
 * restored to System at the end — the VU7/DU4 drive).
 */
@OptIn(ExperimentalTestApi::class)
class P5PolishRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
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

    private fun openSecurity() {
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Defense System report"), 10_000)
    }

    // Note: leaving Settings for the Defense destination
    // disposes the Settings composition, so its remembered
    // sub-screen resets — the report's Back lands on the
    // hub, not the Security sub-screen (pre-existing
    // navigation behaviour, verified in the P5 run).

    private fun assertLabelsAsWritten(capturePrefix: String) {
        // The Settings Defense section's label, as written.
        rule.onNodeWithText("Defense System").assertIsDisplayed()
        rule.onNodeWithText("DEFENSE SYSTEM").assertDoesNotExist()
        // Sanity: we are on the Defense controls (tags unchanged).
        rule.onNodeWithTag("defense-screening").assertExists()
        save("$capturePrefix-settings-defense.png")
        // The report's group labels, same rule.
        rule.onNodeWithText("Defense System report").performScrollTo()
        rule.onNodeWithText("Defense System report").performClick()
        rule.waitUntilExactlyOneExists(hasText("Before you sign"), 10_000)
        rule.onNodeWithText("Before you sign").assertIsDisplayed()
        rule.onNodeWithText("BEFORE YOU SIGN").assertDoesNotExist()
        rule.onNodeWithText("Records").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("RECORDS").assertDoesNotExist()
        save("$capturePrefix-defense-report.png")
        rule.onNodeWithText("← Back").performScrollTo()
        rule.onNodeWithText("← Back").performClick()
        // Back lands on the hub (see note above).
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
    }

    private fun pickAppearance(label: String) {
        rule.onNodeWithTag("settings-hub-appearance").performScrollTo()
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance:", substring = true), 10_000)
        // The picker field carries the current value in its
        // text ("Appearance: System"); open it and choose the
        // target (the VU7HomeSleekTest drive).
        val pickerText = if (label == "Dark") "Appearance: System" else "Appearance: Dark"
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText(pickerText, substring = true))
        rule.onNodeWithText(pickerText).performClick()
        rule.onNodeWithText(label).performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: $label"), 10_000)
    }

    @Test
    fun sectionLabelsRenderAsWrittenLightAndDark() {
        importWallet()
        tapNav("Settings")
        openSecurity()
        assertLabelsAsWritten("p5-light")

        // Dark, through the app's own picker (VU4).
        pickAppearance("Dark")
        tapNav("Portfolio")
        rule.waitForHomeTotal(10_000)
        tapNav("Settings")
        openSecurity()
        assertLabelsAsWritten("p5-dark")

        // Restore System for later classes.
        pickAppearance("System")
    }
}
