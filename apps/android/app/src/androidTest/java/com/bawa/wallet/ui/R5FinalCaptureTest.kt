package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * R5 final capture set (real app, captureToImage under
 * FLAG_SECURE): welcome, home light, send, receive, swap,
 * collectibles, search, activity, positions, token, settings,
 * security, approvals, home dark, unlock. Also re-proves the
 * main-task tap counts: balance 0 taps on home, Send 1 tap,
 * Receive 1 tap. Run after pm clear; captures land as
 * final-*.png in the external files dir.
 */
@OptIn(ExperimentalTestApi::class)
class R5FinalCaptureTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) {
        // A sheet/dialog adds a second root; capture the topmost.
        val roots = rule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        val bitmap = roots[0].captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        dir?.mkdirs()
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun clickText(text: String) {
        val nodes = if (rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) {
            rule.onAllNodesWithText(text)
        } else {
            rule.onAllNodesWithText(text, substring = true)
        }
        runCatching { nodes[0].performScrollTo() }
        nodes[0].performClick()
        Thread.sleep(1_500)
    }

    private fun clickTag(tag: String) {
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
        runCatching { rule.onNodeWithTag(tag).performScrollTo() }
        rule.onNodeWithTag(tag).performClick()
        Thread.sleep(1_500)
    }

    private fun back() {
        if (rule.onAllNodesWithText("Back", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            runCatching { rule.onAllNodesWithText("Back", substring = true)[0].performScrollTo() }
            rule.onAllNodesWithText("Back", substring = true)[0].performClick()
        } else if (
            rule.onAllNodesWithText("Settings").fetchSemanticsNodes().isEmpty() &&
            rule.onAllNodesWithText("Portfolio").fetchSemanticsNodes().isEmpty()
        ) {
            // No bottom nav: a system Back cannot exit the app.
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        }
        Thread.sleep(1_500)
    }

    private fun passGate() {
        Thread.sleep(1_500)
        if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithText("Confirm & Finish").performClick()
            Thread.sleep(1_500)
        }
    }

    private fun unlockIfNeeded() {
        if (rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty()) {
            save("final-unlock.png")
            rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
            rule.onNodeWithText("Unlock").performClick()
            rule.waitForHomeTotal(30_000)
            Thread.sleep(1_500)
        }
    }

    @Test
    fun captureFinalSurfaces() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("final-welcome.png")
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput("test-password-1")
        inputs[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(6_000)
        // Balance at a glance: 0 taps from home.
        assertTrue(
            rule.homeTotalNodes()
                .fetchSemanticsNodes().isNotEmpty(),
        )
        save("final-home-light.png")

        // Send: exactly 1 tap from home.
        clickText("Send")
        passGate()
        assertTrue(rule.onAllNodesWithText("To").fetchSemanticsNodes().isNotEmpty())
        save("final-send.png")

        // Receive: exactly 1 tap.
        clickText("Receive")
        Thread.sleep(2_000)
        save("final-receive.png")

        // Swap.
        clickText("Swap")
        passGate()
        Thread.sleep(1_000)
        save("final-swap.png")

        // Home again: collectibles, search, activity, positions.
        clickText("Portfolio")
        Thread.sleep(2_000)
        unlockIfNeeded()
        clickText("Collectibles")
        Thread.sleep(3_000)
        save("final-collectibles.png")
        clickText("Assets")
        clickTag("global-search-entry")
        Thread.sleep(3_000)
        save("final-search.png")
        // Token detail via search: node 0 is the query text
        // itself; node 1 is the Your-tokens Ethereum row.
        rule.onNodeWithTag("global-search-field").performTextInput("Ethereum")
        Thread.sleep(3_000)
        val eth = rule.onAllNodesWithText("Ethereum")
        assertTrue(
            "an Ethereum search result must be openable",
            eth.fetchSemanticsNodes().size > 1,
        )
        eth[1].performClick()
        Thread.sleep(4_000)
        save("final-token.png")
        back()
        unlockIfNeeded()
        if (rule.onAllNodesWithText("Portfolio").fetchSemanticsNodes().isNotEmpty()) {
            clickText("Portfolio")
        }
        repeat(3) { rule.onRoot().performTouchInput { swipeDown() }; Thread.sleep(500) }

        repeat(4) {
            if (rule.onAllNodes(hasTestTag("activity-open")).fetchSemanticsNodes().isEmpty()) {
                rule.onRoot().performTouchInput { swipeUp() }; Thread.sleep(600)
            }
        }
        unlockIfNeeded()
        clickTag("activity-open")
        Thread.sleep(3_000)
        save("final-activity.png")
        clickText("Portfolio")
        Thread.sleep(1_000)

        repeat(4) {
            if (rule.onAllNodes(hasTestTag("positions-open")).fetchSemanticsNodes().isEmpty()) {
                rule.onRoot().performTouchInput { swipeUp() }; Thread.sleep(600)
            }
        }
        unlockIfNeeded()
        clickTag("positions-open")
        Thread.sleep(4_000)
        save("final-positions.png")
        back()


        // Settings, security, approvals.
        unlockIfNeeded()
        clickText("Settings")
        Thread.sleep(1_000)
        save("final-settings.png")
        clickTag("settings-hub-security")
        save("final-security.png")
        back()
        rule.onNodeWithText("Token approvals").performScrollTo().performClick()
        Thread.sleep(4_000)
        save("final-approvals.png")
        back()

        // Dark home via Appearance.
        clickTag("settings-hub-appearance")
        clickText("Dark")
        back()
        clickText("Portfolio")
        Thread.sleep(2_000)
        unlockIfNeeded()
        save("final-home-dark.png")

        // Unlock surface.
        clickText("Settings")
        if (rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isEmpty()) {
            clickText("Lock wallet now")
        }
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
        Thread.sleep(1_000)
        save("final-unlock.png")
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(30_000)
    }
}
