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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * R3 rebuild evidence (real app, captureToImage under
 * FLAG_SECURE): home → collectibles → search idle/results →
 * activity → positions → approvals. Run after pm clear;
 * captures land as r3-capture-*.png in external files dir.
 */
@OptIn(ExperimentalTestApi::class)
class R3CaptureTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val dir = args.getString("additionalTestOutputDir")?.let { File(it) }
            ?: androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .targetContext.getExternalFilesDir(null)
        dir?.mkdirs()
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun captureR3Surfaces() {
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
        save("r3-capture-home.png")

        // Collectibles segment (empty/loading states as read).
        rule.onNodeWithText("Collectibles").performClick()
        Thread.sleep(4_000)
        save("r3-capture-collectibles.png")
        rule.onNodeWithText("Assets").performClick()
        Thread.sleep(1_000)

        // Search idle, then a no-results query.
        rule.onNodeWithTag("global-search-entry").performClick()
        Thread.sleep(3_000)
        save("r3-capture-search-idle.png")
        rule.onNodeWithTag("global-search-field").performTextInput("zzqqxnomatch")
        Thread.sleep(3_000)
        save("r3-capture-search-noresults.png")
        if (rule.onAllNodesWithText("Back", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("Back", substring = true).performClick()
        } else {
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        }
        Thread.sleep(1_000)

        // Activity via the footer row (lazy: swipe it into composition).
        repeat(4) {
            if (rule.onAllNodes(hasTestTag("activity-open")).fetchSemanticsNodes().isEmpty()) {
                rule.onRoot().performTouchInput { swipeUp() }; Thread.sleep(600)
            }
        }
        rule.onNodeWithTag("activity-open").performClick()
        Thread.sleep(4_000)
        save("r3-capture-activity.png")
        rule.onAllNodesWithText("Portfolio", substring = true)[0].performClick()
        Thread.sleep(1_000)

        // Positions via the footer row.
        repeat(4) {
            if (rule.onAllNodes(hasTestTag("positions-open")).fetchSemanticsNodes().isEmpty()) {
                rule.onRoot().performTouchInput { swipeUp() }; Thread.sleep(600)
            }
        }
        rule.onNodeWithTag("positions-open").performClick()
        Thread.sleep(5_000)
        save("r3-capture-positions.png")
        rule.onNodeWithText("Back", substring = true).performClick()
        Thread.sleep(1_000)

        // Approvals via Settings.
        rule.onNodeWithText("Settings").performClick()
        Thread.sleep(1_500)
        rule.onNodeWithText("Token approvals").performScrollTo().performClick()
        Thread.sleep(5_000)
        save("r3-capture-approvals.png")
    }
}
