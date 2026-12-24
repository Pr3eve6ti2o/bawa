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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.asAndroidBitmap
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * MK-3 (real app): the one-hue ladder and the new icon set on
 * the shipped surfaces.
 *
 *  · Home in light and dark: the ladder grounds the screen
 *    (captures mk3-home-light/dark.png) and the bottom nav
 *    carries the AppIcons pairs — the five tab content
 *    descriptions are asserted unchanged ("Portfolio",
 *    "Send", "Swap", "Receive", "Settings"), which is the
 *    icon-swap contract: glyphs changed, semantics didn't.
 *  · Selecting Swap settles on the solid pair state
 *    (capture mk3-nav-swap.png, taken after idle — the pop
 *    itself is a Motion-token animation; its two end states
 *    are what a test can honestly assert, and
 *    MK3CraftHarnessTest covers the component at both
 *    animator scales).
 *  · The Settings hub shows the swapped rows (Accounts,
 *    Token approvals, Contacts, Security & privacy) in both
 *    themes (captures mk3-hub-light/dark.png).
 *
 * One continuous session on one import, the suite's real-app
 * pattern. Captures land in the app's external files dir for
 * the tourMK/ pull.
 */
@OptIn(ExperimentalTestApi::class)
class MK3RealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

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
    fun ladderNavAndHubFlow() {
        importWallet()

        // The nav contract: five tabs, descriptions unchanged.
        // NavigationBarItem merges its descendants' semantics,
        // so the icon's description lives in the unmerged tree.
        for (label in listOf("Portfolio", "Send", "Swap", "Receive", "Settings")) {
            assertTrue(
                "nav tab $label missing",
                rule.onAllNodesWithContentDescription(label, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty(),
            )
        }
        rule.onNodeWithContentDescription("Portfolio", useUnmergedTree = true)
            .assertIsDisplayed()
        save("mk3-home-light.png")

        // Swap selection settles on the solid glyph.
        tapNav("Swap")
        rule.waitForIdle()
        save("mk3-nav-swap.png")
        tapNav("Portfolio")
        rule.waitForIdle()

        hubStep()
        save("mk3-hub-light.png")

        // Dark via the appearance picker (the MK-1 pattern).
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System", substring = true), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: System", substring = true))
        rule.onNodeWithText("Appearance: System").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)

        tapNav("Portfolio")
        rule.waitForIdle()
        save("mk3-home-dark.png")
        hubStep()
        save("mk3-hub-dark.png")

        // Restore System for whatever runs after this class.
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark", substring = true), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: Dark", substring = true))
        rule.onNodeWithText("Appearance: Dark").performClick()
        rule.onNodeWithText("System").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System"), 10_000)
    }

    /** The hub with its MK-3 rows. performScrollToNode is
     *  itself the existence assertion (it fails when the node
     *  is absent); assertIsDisplayed is used only where the
     *  node is known to be in the viewport. */
    private fun hubStep() {
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Accounts"), 10_000)
        rule.onNodeWithText("Accounts").assertIsDisplayed()
        rule.onNodeWithText("Token approvals").assertIsDisplayed()
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Contacts"))
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Security & privacy"))
        rule.onNodeWithText("Security & privacy").assertIsDisplayed()
        // Back to the top for the capture.
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Accounts"))
    }
}
