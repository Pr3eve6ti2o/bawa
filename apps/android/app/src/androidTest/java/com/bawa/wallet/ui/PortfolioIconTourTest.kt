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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * Evidence for the V13 correction (3 Dec 2026): the official chain
 * logos as they render in the REAL app — the Portfolio asset list
 * at production size, scrolled through in three captures — rather
 * than the oversized harness rows of V13ChainIconsTest. Bawa
 * judged the harness shot as looking generated; these captures
 * show the same bundled assets in situ.
 */
@OptIn(ExperimentalTestApi::class)
class PortfolioIconTourTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun saveCapture(name: String) = saveRootCapture(rule, name)

    @Test
    fun portfolioIconTour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNode(hasText("Import recovery phrase")).performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNode(hasText("Continue")).performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNode(hasText("Create wallet")).performClick()
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        // Batch13: Home rows are unified family rows titled
        // by symbol (MNT/xDAI), not chain names (Mantle/
        // Gnosis) — stale since AssetFamily (batch 2).
        // Let balances settle so every chain row is present.
        Thread.sleep(6_000)
        saveCapture("icon-tour-1.png")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("MNT"))
        Thread.sleep(800)
        saveCapture("icon-tour-2.png")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("xDAI"))
        Thread.sleep(800)
        saveCapture("icon-tour-3.png")
    }
}
