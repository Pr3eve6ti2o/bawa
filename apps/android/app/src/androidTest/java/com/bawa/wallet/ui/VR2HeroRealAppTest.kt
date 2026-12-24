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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * VR-2 (real app): the shipped hero's integration — the owl
 * watermark renders inside the shipped hero, the account
 * chip is present, and the allocation strip obeys its rule
 * against whatever the test account actually holds: present
 * only with >= 2 segment nodes, and GONE once balances are
 * hidden via the hero's own eye toggle, whatever the
 * portfolio holds (the S1 invariant, proven balance-
 * independently). The populated multi-chain state itself is
 * proven on the real pieces by VR2HeroHarnessTest — a funded
 * two-chain portfolio cannot be staged for this account.
 *
 * One continuous flow (the suite's real-app pattern): the
 * scenarios share one import.
 *
 * Captures land in the app's external files dir as vr2-*.png
 * (pulled into tourVR/ at verification).
 */
@OptIn(ExperimentalTestApi::class)
class VR2HeroRealAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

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
    fun heroWatermarkAndStripRuleFlow() {
        importWallet()
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        // The watermark is part of the shipped hero.
        rule.onNodeWithTag("hero-owl-watermark").assertExists()
        rule.onNodeWithTag("account-chip").assertExists()
        // The strip obeys its rule against the real snapshot:
        // absent with zero segments, or present with >= 2.
        val segments = rule.onAllNodesWithTag("hero-allocation-segment")
            .fetchSemanticsNodes().size
        if (segments == 0) {
            rule.onNodeWithTag("hero-allocation-strip").assertDoesNotExist()
        } else {
            assertTrue("strip present implies >= 2 chains", segments >= 2)
            rule.onNodeWithTag("hero-allocation-strip").assertExists()
        }
        save("vr2-home-realapp-light.png")
        // Hide balances via the hero's own eye: the total
        // masks and the strip must be gone, whatever the
        // portfolio holds — no proportion may leak.
        rule.onNodeWithTag("hero-visibility-toggle").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasText(BalancePrivacy.MASK)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("hero-allocation-strip").assertDoesNotExist()
        rule.onAllNodesWithTag("hero-allocation-segment").assertCountEquals(0)
        save("vr2-home-realapp-hidden.png")
        // Restore for the next class sharing this wallet.
        rule.onNodeWithTag("hero-visibility-toggle").performClick()
        rule.waitForIdle()
    }
}
