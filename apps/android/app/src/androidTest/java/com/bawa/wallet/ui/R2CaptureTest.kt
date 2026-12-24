package com.bawa.wallet.ui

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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * R2 rebuild evidence (real app, captureToImage under
 * FLAG_SECURE): import test mnemonic → Send (recipient-first)
 * → Receive (chain-scope subtitle) → Swap (tolerance row
 * clear of the pinned CTA). Run after pm clear.
 */
@OptIn(ExperimentalTestApi::class)
class R2CaptureTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun passGate() {
        Thread.sleep(1_500)
        if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithText("Confirm & Finish").performClick()
            Thread.sleep(1_500)
        }
    }

    @Test
    fun captureR2Surfaces() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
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
        Thread.sleep(8_000)

        // Send: recipient-first — "To" sits above the amount hero.
        rule.onNodeWithText("Send").performClick()
        passGate()
        val toY = rule.onNodeWithText("To").fetchSemanticsNode().boundsInRoot.top
        val heroY = rule.onNodeWithTag("amount-hero").fetchSemanticsNode().boundsInRoot.top
        assertTrue("recipient field must lead the form", toY < heroY)
        save("r2-after-send.png")

        // Receive: QR-first with the chain-scope subtitle.
        rule.onNodeWithText("Receive").performClick()
        Thread.sleep(2_000)
        assertTrue(
            "chain-scope subtitle must show",
            rule.onAllNodesWithText("only", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        save("r2-after-receive.png")

        // Swap: tolerance row scrolls fully clear of the CTA.
        rule.onNodeWithText("Swap").performClick()
        passGate()
        rule.onNodeWithTag("swap-slippage-row").performScrollTo()
        Thread.sleep(800)
        val rowBottom = rule.onNodeWithTag("swap-slippage-row")
            .fetchSemanticsNode().boundsInRoot.bottom
        val ctaTop = rule.onNodeWithTag("swap-get-quote-cta")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue("tolerance row must clear the pinned CTA", rowBottom <= ctaTop)
        save("r2-after-swap.png")
    }
}
