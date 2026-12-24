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
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * UPSTREAM-DATA Batch 2 (real app): the nineteen A2 chains
 * wired as built-ins — visible in the Networks screen's
 * built-in list, and counted by the Data details sheet
 * (Chain.ALL drives "Networks checked").
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB2EvmChainsTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Capture the Data details sheet itself, by its content tag.
     *  Root captures do not work for this sheet: with the sheet open
     *  there are two roots, but captureToImage() on either returns
     *  the activity window (verified by dumping both roots), so the
     *  sheet is captured by its own content node instead. */
    private fun saveSheet(name: String) {
        // The sheet must still be open at capture time — fail loudly if not.
        check(rule.onAllNodesWithText("Networks checked").fetchSemanticsNodes().isNotEmpty()) {
            "Data details sheet closed before capture"
        }
        val bitmap = rule.onNodeWithTag("data-details-sheet").captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun importWallet() {
        // Same three launch states as ImportedB1LicencesTest:
        // onboarding, Unlock over an earlier vault, or
        // straight into the app.
        var settled = false
        for (i in 0 until 30) {
            if (rule.onAllNodesWithText("Create new wallet").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty() ||
                rule.homeTotalNodes().fetchSemanticsNodes().isNotEmpty()
            ) {
                settled = true
                break
            }
            Thread.sleep(1_000)
        }
        assertTrue("neither onboarding, unlock nor portfolio appeared", settled)
        if (rule.homeTotalNodes().fetchSemanticsNodes().isNotEmpty()) {
            return // already in — nothing to import
        }
        if (rule.onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
            rule.onNodeWithText("Unlock").performClick()
            rule.waitForHomeTotal(20_000)
            return
        }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)
    }

    @Test
    fun networksScreenListsNewBuiltIns() {
        importWallet()
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("networks-intro-details"), 10_000)
        // The "Built in:" paragraph lives inside the
        // collapsed Details expander (ADJ/QA-015) — tap
        // it open first, as the directory test does for
        // its own sentinel.
        rule.onNodeWithTag("networks-intro-details").performScrollTo()
        rule.onNodeWithTag("networks-intro-details").performClick()
        rule.waitUntilExactlyOneExists(hasText("Built in:", substring = true), 10_000)
        for (name in listOf("Sonic", "Monad", "HyperEVM", "World Chain", "Tempo", "Sei")) {
            // isNotEmpty, not ExactlyOne: the same name can
            // also sit in the directory list below the form.
            rule.waitUntil(10_000) {
                rule.onAllNodesWithText(name, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        save("upstream-b2-networks-builtins.png")
    }

    @Test
    fun dataDetailsCountsThirtyOneNetworks() {
        importWallet()
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("home-data-details"))
        rule.onNodeWithTag("home-data-details").performClick()
        rule.waitUntilExactlyOneExists(hasText("Balances"), 10_000)
        rule.waitUntilExactlyOneExists(hasText("Networks checked"), 10_000)
        // Twelve v1/B25 built-ins + nineteen A2 chains.
        // isNotEmpty, not ExactlyOne: "31" can also occur
        // inside another figure on the sheet.
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("31").fetchSemanticsNodes().isNotEmpty()
        }
        saveSheet("upstream-b2-data-details.png")
    }
}
