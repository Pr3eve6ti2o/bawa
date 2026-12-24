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
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * RP2 (audit 2026-12): reproduction evidence for the reported
 * "token logos and pricing don't display" problem. Drives the
 * REAL app with the standard test mnemonic and captures the
 * Portfolio, the Swap token picker (the surface that lists the
 * registry ERC-20s) and the Swap form after selecting USDC —
 * the three places a user would judge whether logos render.
 * Evidence only; asserts nothing about icon pixels.
 */
@OptIn(ExperimentalTestApi::class)
class Rp2ReproTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun saveTop(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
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
        rule.waitForHomeTotal(30_000)
    }

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun passGateIfPresent() {
        val gates = rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes()
        if (gates.isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
        }
    }

    @Test
    fun rp2IconAndPriceRepro() {
        importWallet()
        // Let balances, prices and any held-token rows settle.
        Thread.sleep(12_000)
        saveTop("rp2-portfolio.png")

        tapNav("Swap")
        Thread.sleep(1_500)
        passGateIfPresent()
        Thread.sleep(2_000)
        rule.onNodeWithTag("swap-from-selector").performClick()
        // Picker list + Coil image loads.
        Thread.sleep(9_000)
        saveTop("rp2-swap-picker.png")

        // Select USD Coin (first match) — the sheet closes and the
        // Swap form's From panel shows USDC's icon in the main window.
        // DEEP-FIX (DL-048): an absent USDC row is an explicit
        // Assume-skip with a reason, not a silent pass that
        // captured only the portfolio.
        val usdc = rule.onAllNodesWithText("USD Coin").fetchSemanticsNodes()
        org.junit.Assume.assumeTrue(
            "USDC row absent from the swap picker — the rp2-swap-form-usdc capture leg cannot run",
            usdc.isNotEmpty(),
        )
        rule.onAllNodesWithText("USD Coin")[0].performClick()
        Thread.sleep(5_000)
        saveTop("rp2-swap-form-usdc.png")
    }
}
