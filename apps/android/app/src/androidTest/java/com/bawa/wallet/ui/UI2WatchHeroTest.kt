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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * UI2-1 (UI pass, audit 2026-12): the watch-only Home hero,
 * real app. Reuses the RP2F watch drive (import the test
 * wallet, watch the well-known 0xd8dA…6045 account from the
 * Accounts screen) and pins the repaired chip:
 *
 *  - UNNAMED watch: the stored fallback name already embeds
 *    the short address, so the old "name · address" chip
 *    printed it twice (rp2fix-watch-portfolio.png). The chip
 *    must now show the address exactly once, with no "Watch"
 *    prefix, and the WATCH-ONLY badge must stay on one line
 *    (it wrapped letter-by-letter, nine lines tall).
 *  - NAMED watch: the chip shows the name alone.
 *
 * Captures land in the app's external files dir as
 * ui2-watch-hero-*.png (the verification stage pulls them
 * into tourUI2/). One continuous flow: real-app classes
 * share wallet state across methods, so the legs run in
 * sequence inside a single test (the MK1HomeReceiveTest
 * lesson).
 */
@OptIn(ExperimentalTestApi::class)
class UI2WatchHeroRealAppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val vitalikShort = "0xd8dA…6045"
    private val dead = "0x000000000000000000000000000000000000dEaD"

    private fun saveTop(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation()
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
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
    }

    private fun openAccounts() {
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 15_000)
    }

    /** Adds a watch account; an address target is added and
     *  selected synchronously by the ViewModel. */
    private fun addWatch(address: String, name: String?) {
        rule.onNodeWithTag("watch-address").performScrollTo()
        rule.onNodeWithTag("watch-address").performTextInput(address)
        if (name != null) {
            rule.onNodeWithTag("watch-name").performScrollTo()
            rule.onNodeWithTag("watch-name").performTextInput(name)
        }
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Watching", substring = true), 15_000)
    }

    private fun backToPortfolio() {
        rule.onNodeWithText("← Portfolio").performScrollTo()
        rule.onNodeWithText("← Portfolio").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("account-chip"), 15_000)
    }

    /** The merged chip's full text (label + badge + avatar
     *  initial, as the merged clickable carries them). */
    private fun chipText(): String {
        val node = rule.onNodeWithTag("account-chip").fetchSemanticsNode()
        return node.config[SemanticsProperties.Text]
            .joinToString("") { it.text }
    }

    private fun occurrences(haystack: String, needle: String): Int =
        haystack.split(needle).size - 1

    @Test
    fun watchHeroShowsTheAddressOnceAndTheBadgeOnOneLine() {
        importWallet()

        // --- Unnamed watch (the defect case) ---
        openAccounts()
        addWatch(vitalik, name = null)
        backToPortfolio()
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 15_000)

        val chip = chipText()
        assertEquals(
            "chip must show the address exactly once: $chip",
            1, occurrences(chip, vitalikShort),
        )
        assertTrue(
            "chip must not carry the fallback's Watch prefix: $chip",
            !chip.contains("Watch"),
        )
        // The fallback label itself appears nowhere on Home.
        rule.onAllNodesWithText("Watch $vitalikShort", substring = true)
            .assertCountEquals(0)

        // The badge: one node, and geometrically one line —
        // no taller than the chip row that contains it, and
        // the chip itself stays a one-line chip (the defect
        // made the badge ~9 lines and the chip grew with it).
        rule.onAllNodesWithTag("watch-badge", useUnmergedTree = true)
            .assertCountEquals(1)
        val density = InstrumentationRegistry.getInstrumentation()
            .targetContext.resources.displayMetrics.density
        val badgeHeight = rule.onNodeWithTag("watch-badge", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInWindow.height
        val chipHeight = rule.onNodeWithTag("account-chip")
            .fetchSemanticsNode().boundsInWindow.height
        assertTrue(
            "badge taller than its chip row: $badgeHeight vs $chipHeight",
            badgeHeight <= chipHeight,
        )
        assertTrue(
            "chip grew past one line: $chipHeight",
            chipHeight <= 64 * density,
        )
        saveTop("ui2-watch-hero-light.png")

        // --- Named watch: the name alone ---
        openAccounts()
        addWatch(dead, name = "Cold storage")
        backToPortfolio()
        rule.waitUntilExactlyOneExists(hasText("Cold storage"), 15_000)
        val namedChip = chipText()
        assertTrue(
            "named chip must show the name: $namedChip",
            namedChip.contains("Cold storage"),
        )
        assertEquals(
            "named chip must not append an address: $namedChip",
            0, occurrences(namedChip, "0x0000"),
        )
        saveTop("ui2-watch-hero-named-light.png")

        // --- Dark capture of the watch hero (appearance
        // picker, the MK1HomeReceiveTest drive; restore
        // System at the end) ---
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: System", substring = true), 10_000)
        rule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Appearance: System", substring = true))
        rule.onNodeWithText("Appearance: System").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.waitUntilExactlyOneExists(hasText("Appearance: Dark"), 10_000)
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasTestTag("account-chip"), 15_000)
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 15_000)
        assertEquals(
            "dark chip must still show the name alone",
            0, occurrences(chipText(), "0x0000"),
        )
        saveTop("ui2-watch-hero-dark.png")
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
}
