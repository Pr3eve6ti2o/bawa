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
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nft.NftHideKey
import com.bawa.wallet.nft.NftHideRules
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.screens.CollectiblesSegmentContent
import com.bawa.wallet.ui.screens.OnboardingScreen
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

// F5 (DL-209): split from DU8OnboardingCollectiblesTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

/**
 * DU-8 (real app): Unlock after the dots-row removal — the
 * password field's own masking bullets are the only length
 * echo (the row had no semantics, so the captures are the
 * absence evidence). Dark is reached the real way: import,
 * set Appearance → Dark, lock, capture; System is restored
 * at the end. The B16 unlock flow itself (lock from the
 * Settings hub, password, home) is the drive.
 */
@OptIn(ExperimentalTestApi::class)
class DU8UnlockFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    /** Bottom-nav label — the lowest node with this text is the nav item. */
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
        rule.waitForHomeTotal(20_000)
    }

    /** VM-verification fix (recorded in branches/DU-8): from a
     *  sub-screen (Appearance, after the dark pick) the nav tap
     *  stays on the sub-screen — "Lock wallet now" lives on the
     *  hub, one Back up (the S5AutoLockTest pattern). The hub
     *  carries its OWN "← Back" (to Portfolio), so the
     *  discriminator is the absence of the hub rows, not the
     *  presence of a Back label. */
    private fun backToHubIfNeeded() {
        val onHub = rule.onAllNodesWithTag("settings-hub-appearance")
            .fetchSemanticsNodes().isNotEmpty()
        if (!onHub &&
            rule.onAllNodesWithText("← Back").fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.onNodeWithText("← Back").performClick()
        }
    }

    /** Batch 10: Settings is a row inside More now. */
    private fun openSettingsHub() {
        if (rule.onAllNodesWithTag("settings-hub-appearance")
                .fetchSemanticsNodes().isEmpty()
        ) {
            tapNav("More")
            rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
            rule.onNodeWithTag("more-settings").performClick()
        }
    }

    private fun lockFromSettingsHub() {
        openSettingsHub()
        backToHubIfNeeded()
        // Batch 10: Lock is pinned below the hub scroller
        // (tag settings-lock), not a scrollable row.
        rule.waitUntilExactlyOneExists(hasTestTag("settings-lock"), 10_000)
        rule.onNodeWithTag("settings-lock").performClick()
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 10_000)
    }

    @Test
    fun unlockWithoutDotsLightAndDark() {
        importWallet()
        lockFromSettingsHub()
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        du8SaveCapture(rule, "du8-unlock-light.png")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(20_000)

        // Dark, the real way: Appearance → Dark, then lock.
        openSettingsHub()
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        // Batch 10: mode chips are direct (Light/Dark/Night/
        // System), no "Appearance: X" row anymore.
        rule.waitUntilExactlyOneExists(hasText("Dark"), 10_000)
        rule.onNodeWithText("Dark").performClick()
        Thread.sleep(800)
        lockFromSettingsHub()
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        du8SaveCapture(rule, "du8-unlock-dark.png")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(20_000)

        // Restore System for the classes that follow.
        openSettingsHub()
        backToHubIfNeeded()
        rule.waitUntilExactlyOneExists(hasText("Appearance", substring = true), 10_000)
        rule.onNodeWithTag("settings-hub-appearance").performClick()
        rule.waitUntilExactlyOneExists(hasText("System"), 10_000)
        rule.onNodeWithText("System").performClick()
        Thread.sleep(800)
    }
}
