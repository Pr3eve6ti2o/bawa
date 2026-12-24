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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * VU7c (real app): originally — the hero's freshness line opens
 * the Data details sheet, whose Balances row is the same string.
 * MK-1 (see the adaptation note on the test): the hero line is
 * retired; the sheet is the fact's only home, opened from the
 * footer's "Data details" button. Light capture on arrival; the
 * dark capture drives the VU4 appearance picker to Dark and
 * back to System, as VURealAppTest does.
 */
@OptIn(ExperimentalTestApi::class)
class VU7HomeSleekTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Capture the topmost root — with a bottom sheet open
     * there are two roots and onRoot() is ambiguous. */
    private fun saveTopmost(name: String) {
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val idx = roots.indices.minByOrNull { roots[it].boundsInWindow.top } ?: 0
        val bitmap = rule.onAllNodes(isRoot())[idx].captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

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
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)
    }

    @Test
    fun dataDetailsCarriesFreshnessLightAndDark() {
        // MK-1 adaptation (recorded in branches/MK-1-craft-small.md):
        // the hero freshness LINE is retired (the brief's hero
        // de-texting) — the freshness fact now lives ONLY in the
        // Data details sheet, whose Balances row is the same
        // string. This class now proves: no line on the hero, and
        // the sheet — opened from the footer's "Data details"
        // button — still carries the fact, in both themes.
        importWallet()
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("hero-freshness").assertDoesNotExist()
        save("vu7-home-light.png")

        // One tap from the footer: the Data details sheet.
        // ("Balances" is sheet-only, so it keys the wait.)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("home-data-details"))
        rule.onNodeWithTag("home-data-details").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Balances").fetchSemanticsNodes().isNotEmpty()
        }
        saveTopmost("vu7-home-data-details.png")
        // Dismiss via the scrim (the VURealAppTest technique —
        // a dispatcher back press finishes the activity here).
        val rootCount = rule.onAllNodes(isRoot()).fetchSemanticsNodes().size
        rule.onAllNodes(isRoot())[rootCount - 1].performTouchInput {
            down(Offset(540f, 150f))
            up()
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Balances").fetchSemanticsNodes().isEmpty()
        }

        // Dark: drive the app's own appearance picker, return
        // home, capture, restore System for later classes.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // the picker lives in the hub's Appearance sub-screen.
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System", substring = true), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: System", substring = true))
        rule.onNodeWithText("Appearance: System").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        tapNav("Portfolio")
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("hero-freshness").assertDoesNotExist()
        save("vu7-home-dark.png")
        tapNav("Settings")
        // DU-4: the tab switch reset Settings to the hub — open
        // the Appearance sub-screen, then the picker.
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: Dark", substring = true))
        rule.onNodeWithText("Appearance: Dark").performClick()
        rule.onNodeWithText("System").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System"), 10_000)
    }
}
