package com.bawa.wallet.ui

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
 * DU-8 (real app, fresh install): the Welcome step and the
 * first two create-path steps after the one-idea audit — the
 * brand header lives on Welcome only (each later step leads
 * with its own headline), W2-1's three points stay on the
 * surface verbatim, G31a's progress is untouched. B16 copy is
 * asserted unchanged throughout. (RP1F later replaced G31b's
 * hold control with the latched reveal — the step-2 assertion
 * below follows it; recorded in branches/RP1F-create-flow-fix.md.)
 * One method: the class's app state is a fresh install, and
 * the flow is the install's own first run.
 */
@OptIn(ExperimentalTestApi::class)
class DU8WelcomeFlowTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun welcomeAndIntroStepsLight() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        // The brand header is Welcome's furniture: headline +
        // the one promise line + the two B16 actions.
        rule.onNodeWithText("Bawa wallet").assertIsDisplayed()
        // Batch 10: the promise line was deleted in the
        // minimal-Welcome pass; the two actions are the copy.
        rule.onNodeWithText("Import recovery phrase").assertIsDisplayed()
        du8SaveCapture(rule, "du8-welcome-light.png")

        rule.onNodeWithText("Create new wallet").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 1 of 4"), 10_000)
        // On the step, the brand header is gone — the step's
        // own headline leads (one headline per screen).
        rule.onNodeWithText("Bawa wallet").assertDoesNotExist()
        rule.onNodeWithText("Backup matters").assertIsDisplayed()
        // W2-1's three points stay on the surface, verbatim.
        rule.onNodeWithText(
            "Your recovery phrase is the only way back into this wallet " +
                "if this phone is lost, broken or replaced.",
        ).assertIsDisplayed()
        rule.onNodeWithText("Nobody can recover it for you", substring = true)
            .assertExists()
        rule.onNodeWithText("Anyone who sees the phrase", substring = true)
            .assertExists()
        du8SaveCapture(rule, "du8-backup-intro-light.png")

        rule.onNodeWithTag("backup-intro-continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 2 of 4"), 10_000)
        // The backup step: concealed grid + the RP1F latched
        // reveal control (was G31b's hold control, backup-hold-reveal).
        rule.onNodeWithTag("backup-reveal").assertExists()
        du8SaveCapture(rule, "du8-backup-step-light.png")
    }
}
