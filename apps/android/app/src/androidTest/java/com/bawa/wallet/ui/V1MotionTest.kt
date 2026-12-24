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
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * V1 evidence: tab switches in the real app now run through
 * AppRoot's AnimatedContent (fade-through). The flow imports the
 * standard test mnemonic, lands on Portfolio, switches to Swap
 * via the bottom nav, asserts the Swap screen's own content
 * rendered after the transition, switches back, and captures the
 * settled Portfolio.
 *
 * Nav items are picked by lowest bounds, as in UiFlowTest:
 * "Swap" also labels a Portfolio quick action, and the bottom
 * nav is always the lowest matching node.
 */
@OptIn(ExperimentalTestApi::class)
class V1MotionTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun clickLowestWithText(text: String) {
        val nodes = rule.onAllNodesWithText(text).fetchSemanticsNodes()
        val navIndex = nodes.indices.maxByOrNull {
            nodes[it].boundsInWindow.bottom
        } ?: 0
        rule.onAllNodesWithText(text)[navIndex].performClick()
    }

    private fun saveCapture(name: String) = saveRootCapture(rule, name)

    @Test
    fun tabSwitchTransitionsRenderDestination() {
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

        // Portfolio is the destination of the gate transition.
        rule.waitForHomeTotal(30_000)

        // Portfolio → Swap through the animated tab switch. The
        // B17 first-use scam gate covers the swap form on a fresh
        // wallet — pass it exactly as U3U4FormCaptureTest does.
        // "Get quote" exists only on the Swap form itself, so its
        // presence proves the destination composed and rendered.
        clickLowestWithText("Swap")
        rule.waitUntilExactlyOneExists(hasText("Tick to continue"), 10_000)
        rule.onNodeWithTag("scam-gate-checkbox").performClick()
        rule.onNodeWithTag("scam-gate-confirm").performClick()
        rule.waitUntilExactlyOneExists(hasText("Get quote"), 10_000)
        Thread.sleep(1_000)
        saveCapture("v1-motion-swap.png")

        // Swap → Portfolio, back through the same transition.
        clickLowestWithText("Portfolio")
        rule.waitForHomeTotal(20_000)
        // Let the fade-through finish so the capture is the
        // settled screen, not a mid-transition frame.
        Thread.sleep(1_500)
        saveCapture("v1-motion-portfolio.png")
    }
}
