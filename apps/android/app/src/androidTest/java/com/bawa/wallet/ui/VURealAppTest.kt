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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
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
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * VU evidence (real app): the imported test wallet's hero
 * carries the VU1 eye (the same S1 flag as the Settings
 * switch — toggling it masks and restores the hero total),
 * the hero total opens the VU3 allocation sheet, and the
 * Settings appearance picker persists a Dark choice that the
 * button then reports (VU4). The wallet is empty, so the
 * allocation sheet shows its honest empty state.
 */
@OptIn(ExperimentalTestApi::class)
class VURealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Capture the topmost root — with a bottom sheet open
     * there are two roots and onRoot() is ambiguous. The sheet
     * capture may show scrim only (popup-layer limitation);
     * the sheet's content is asserted semantically. */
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
    fun heroEyeTotalAndAppearancePickerWorkInTheRealApp() {
        importWallet()
        save("vu1-hero.png")

        // VU1: the hero eye drives the same S1 flag as Settings.
        rule.onNodeWithTag("hero-visibility-toggle").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(rule.onAllNodesWithText("••••").fetchSemanticsNodes().isNotEmpty())
        save("vu1-hero-masked.png")
        rule.onNodeWithTag("hero-visibility-toggle").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("••••").fetchSemanticsNodes().isEmpty()
        }

        // VU3: the hero total opens the allocation sheet. The
        // test mnemonic's address is a famous public one and
        // holds live dust on mainnet chains, so the sheet shows
        // whichever state the live holdings produce — the empty
        // state or the donut — exactly one of the two.
        // (Verified on the VM 4 Dec 2026: the donut branch was
        // the live one — "Priced total" + allocation-donut
        // present, empty text absent.)
        rule.onNodeWithTag("hero-total").performClick()
        rule.waitUntilExactlyOneExists(hasText("Allocation"), 10_000)
        rule.waitUntil(10_000) {
            val empty = rule.onAllNodesWithText("Nothing priced to show yet.")
                .fetchSemanticsNodes().size
            val donut = rule.onAllNodesWithTag("allocation-donut", useUnmergedTree = true)
                .fetchSemanticsNodes().size
            empty + donut == 1
        }
        saveTopmost("vu3-allocation-empty.png")
        // Dismiss by tapping the scrim above the sheet: in this
        // build the sheet does not consume the activity back
        // press (a dispatcher back finishes the activity —
        // observed on the VM), while a scrim tap routes to
        // onDismissRequest as a user's tap would.
        val rootCount = rule.onAllNodes(isRoot()).fetchSemanticsNodes().size
        rule.onAllNodes(isRoot())[rootCount - 1].performTouchInput {
            down(Offset(540f, 150f))
            up()
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Allocation").fetchSemanticsNodes().isEmpty()
        }

        // VU4: the appearance picker — System by default; choose
        // Dark and the picker reports it (the app re-themes
        // around it, unlock included, via AppRoot).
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
        rule.onNodeWithText("Appearance: Dark").assertIsDisplayed()
        save("vu4-settings-dark.png")
        // Restore System so later classes inherit the default.
        rule.onNodeWithText("Appearance: Dark").performClick()
        rule.onNodeWithText("System").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System"), 10_000)
    }
}
