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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * UPSTREAM-DATA Batch 1 (real app): the Licences screen —
 * reached from Settings → Advanced → About → Licences,
 * six title-only rows, the Upstream MIT detail sheet showing
 * the bundled text — and the chain-directory surface
 * showing the eight new Upstream-sourced entries.
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB1LicencesTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun save(name: String) = saveRootCapture(rule, name)

    /** Bottom-nav label — the lowest node with this text is the nav item. */
    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun importWallet() {
        // The launch state settles on one of three
        // screens: onboarding ("Create new wallet"), the
        // Unlock screen ("Welcome back" — a vault from an
        // earlier method in this class), or straight into
        // the app (a vault still unlocked in memory).
        // Wait for whichever appears, then take its path.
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
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(20_000)
    }

    private fun openLicences() {
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Advanced"), 10_000)
        rule.onNodeWithTag("settings-hub-advanced").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("about-section"), 10_000)
        // The About block is the foot of Advanced — scroll
        // the Licences row into view before tapping it.
        rule.onNodeWithTag("about-licences").performScrollTo()
        rule.onNodeWithTag("about-licences").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("licences-screen"), 10_000)
    }

    @Test
    fun licencesListAndGemMitDetail() {
        importWallet()
        openLicences()

        // Six title-only rows, Upstream first.
        for (tag in listOf(
            "licences-upstream-wallet", "licences-inter",
            "licences-jetbrains-mono", "licences-poppins",
            "licences-heroicons", "licences-trust-wallet-core",
        )) {
            // fetchSemanticsNode throws when the row is
            // absent — that IS the assertion here.
            rule.onNodeWithTag(tag).fetchSemanticsNode()
        }
        save("upstream-b1-licences-list.png")

        // The Upstream detail sheet: MIT attribution + the
        // full bundled text, read from assets.
        rule.onNodeWithTag("licences-upstream-wallet").performClick()
        rule.waitUntilExactlyOneExists(hasText("Copyright (c) 2023 Gem Wallet"), 10_000)
        rule.waitUntilExactlyOneExists(
            hasText("Permission is hereby granted", substring = true), 10_000,
        )
        rule.onNodeWithTag("licences-detail-text").fetchSemanticsNode()

        // Back dismisses the sheet; the list is still there.
        Espresso.pressBack()
        rule.waitUntilExactlyOneExists(hasTestTag("licences-screen"), 10_000)
        rule.onNodeWithTag("licences-upstream-wallet").fetchSemanticsNode()
    }

    @Test
    fun chainDirectoryShowsNewEntries() {
        importWallet()
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        // The "Built in" paragraph lives inside a
        // collapsed Details expander (ADJ/QA-015), so it
        // is not a usable sentinel — the directory picker
        // itself (always composed) is.
        rule.waitUntilExactlyOneExists(hasTestTag("net-directory"), 10_000)

        // The directory picker sits below the form — scroll
        // to its search field, then filter to a Batch 1
        // entry: Monad (chain 143, from Upstream's data).
        rule.onNodeWithTag("net-directory-search").performScrollTo()
        rule.onNodeWithTag("net-directory-search").performTextInput("monad")
        rule.waitUntilExactlyOneExists(hasTestTag("net-directory-143"), 10_000)
        save("upstream-b1-chain-directory-monad.png")

        // A second new entry, by the same route.
        rule.onNodeWithTag("net-directory-search").performTextClearance()
        rule.onNodeWithTag("net-directory-search").performTextInput("tempo")
        rule.waitUntilExactlyOneExists(hasTestTag("net-directory-4217"), 10_000)
    }
}
