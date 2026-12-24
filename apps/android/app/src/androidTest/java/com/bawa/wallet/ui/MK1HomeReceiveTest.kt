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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.graphics.asAndroidBitmap
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * MK-1 (real app): the de-duplicated, de-texted Home and the
 * styled receive QR.
 *
 *  · The hero carries NO quick-action row (exactly one "Send"
 *    node on Home — the bottom nav's), NO freshness line and
 *    NO collecting sentence; Scan lives in the hero header
 *    (testTag hero-scan) and opens the scanner.
 *  · The freshness fact is asserted where it now lives: the
 *    Data-details sheet's Balances row (opened from the footer).
 *  · Receive shows the styled QR (same content description,
 *    same card) in light and dark.
 *  · Activity opens from the portfolio footer (the MK-2
 *    empty scene is asserted in MK2ReviewAnchorsTest's
 *    harness — the live feed of the standard test address
 *    is never empty; see activityStep's adaptation note).
 *
 * Captures land in tourMK/ names (mk1-*.png) via the app's
 * external files dir, like every tour before it.
 */
@OptIn(ExperimentalTestApi::class)
class MK1HomeReceiveTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) {
        // Topmost root: with a sheet open there are two roots
        // and onRoot() is ambiguous (the suite's recorded trap).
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

    // One continuous flow (the suite's real-app pattern, cf.
    // DU1HomeTest): a multi-method real-app class shares app
    // state across methods, so only the first method would
    // ever see the Welcome screen — the three scenarios are
    // steps of a single session on a single import.
    @Test
    fun homeReceiveAndActivityFlow() {
        importWallet()
        homeStep()
        receiveStep()
        tapNav("Portfolio")
        activityStep()
    }

    private fun homeStep() {
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        // The retired surfaces are absent.
        rule.onNodeWithTag("hero-freshness").assertDoesNotExist()
        rule.onNodeWithText("Change tracking starts after your first day").assertDoesNotExist()
        // Exactly one "Send" on Home: the bottom nav's. (The
        // hero row used to make it two.)
        assertEquals(
            1,
            rule.onAllNodesWithText("Send").fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            rule.onAllNodesWithText("Receive").fetchSemanticsNodes().size,
        )
        // Scan moved to the hero header and opens the scanner.
        rule.onNodeWithTag("hero-scan").assertIsDisplayed()
        save("mk1-home-light.png")
        rule.onNodeWithTag("hero-scan").performClick()
        rule.waitUntilExactlyOneExists(hasText("Scan payment QR"), 10_000)
        rule.onNodeWithText("← Back").performClick()
        rule.waitForHomeTotal(10_000)

        // The freshness fact, in its new home: the Data-details
        // sheet's Balances row (the same string the hero showed).
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Data details"))
        rule.onNodeWithTag("home-data-details").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Balances").fetchSemanticsNodes().isNotEmpty()
        }
        save("mk1-data-details-light.png")
        val rootCount = rule.onAllNodes(isRoot()).fetchSemanticsNodes().size
        rule.onAllNodes(isRoot())[rootCount - 1].performTouchInput {
            down(Offset(540f, 150f))
            up()
        }
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Balances").fetchSemanticsNodes().isEmpty()
        }
    }

    private fun receiveStep() {
        tapNav("Receive")
        // The asset list: open the Ethereum receive page (the
        // suite's established tag for the first asset row).
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("receive-asset-evm-1-native").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("receive-asset-evm-1-native").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithContentDescription("Receive QR code").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Receive QR code").assertIsDisplayed()
        save("mk1-receive-qr-light.png")

        // Dark via the appearance picker; restore System.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System", substring = true), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: System", substring = true))
        rule.onNodeWithText("Appearance: System").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        tapNav("Receive")
        // The appearance switch resets the receive flow to
        // the asset list (proven by a semantics dump at
        // verification): re-open the Ethereum page, as the
        // light leg did.
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("receive-asset-evm-1-native").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("receive-asset-evm-1-native").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithContentDescription("Receive QR code").fetchSemanticsNodes().isNotEmpty()
        }
        save("mk1-receive-qr-dark.png")
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: Dark", substring = true))
        rule.onNodeWithText("Appearance: Dark").performClick()
        rule.onNodeWithText("System").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System"), 10_000)
    }

    private fun activityStep() {
        // The Activity feed opens from the portfolio footer row.
        // ADAPTED at verification: the original step asserted
        // the "No transactions found yet." empty state in the
        // real app, but that premise is false against live
        // chains — the standard test address has real Ethereum
        // token-transfer history (Blockscout: has_token_
        // transfers=true), so its live feed is never empty.
        // The empty scene itself is asserted deterministically
        // in MK2ReviewAnchorsTest's harness; here the step
        // asserts the feed opens from the footer.
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Activity"))
        rule.onNodeWithTag("activity-open").performClick()
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("activity-export").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            rule.onAllNodesWithTag("activity-filters").fetchSemanticsNodes().isNotEmpty(),
        )
        save("mk1-activity-light.png")
    }
}
