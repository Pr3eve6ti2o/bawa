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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * U1 evidence: the redesigned portfolio home in the real app —
 * import the standard test mnemonic, unlock, let balances settle,
 * capture the hero + asset list.
 */
@OptIn(ExperimentalTestApi::class)
class U1PortfolioCaptureTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun captureRedesignedPortfolio() {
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
        rule.waitForHomeTotal(30_000)
        rule.onNodeWithTag("account-chip").assertExists()
        // DL-212 (F5): assert the redesigned portfolio's
        // observable semantics, not just the account chip —
        // hero label and bottom-nav destinations must exist
        // before the capture is taken as evidence.
        rule.homeTotalNode().assertExists()
        listOf("Home", "Activity", "Settings").forEach { label ->
            assertTrue(
                "nav label $label missing",
                rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty(),
            )
        }
        // Give the balance/price fetches a moment to land.
        Thread.sleep(6_000)
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "u1-portfolio.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
