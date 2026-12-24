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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.WatchOnlyNoticeContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream


// F5 (DL-209): split from G31WatchOnlyTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

@OptIn(ExperimentalTestApi::class)
class G31WatchOnlyRealAppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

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

    @Test
    fun watchAccountBadgesAndRefusesInTheRealApp() {
        importWallet()

        // Accounts → add the watch account by address.
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 15_000)
        rule.onNodeWithTag("watch-address").performScrollTo()
        rule.onNodeWithTag("watch-address").performTextInput(vitalik)
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Watching", substring = true), 15_000)
        // The Accounts screen's only exit is its back row —
        // there is no "Done" button (verification fix).
        rule.onNodeWithText("← Portfolio").performClick()
        Thread.sleep(1_000)

        // The Portfolio chip badges the watch account (wait
        // for the post-navigation state rather than sleeping).
        // The chip is one merged clickable, so the badge's tag
        // only exists in the unmerged tree (its WATCH-ONLY
        // text is what the merged chip carries).
        rule.waitUntilExactlyOneExists(hasText("WATCH-ONLY"), 15_000)
        rule.onAllNodesWithTag("watch-badge", useUnmergedTree = true).assertCountEquals(1)

        // Send refuses with the notice, not a form.
        tapNav("Send")
        rule.waitUntilExactlyOneExists(hasTestTag("watch-only-notice"), 15_000)

        // Switch back to the derived account: the form returns.
        // The chip lives on Portfolio — from the Send tab the
        // user goes back to Portfolio first (verification fix).
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasTestTag("account-chip"), 15_000)
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("account-row-0"), 15_000)
        rule.onNodeWithTag("account-row-0").performScrollTo()
        rule.onNodeWithTag("account-row-0").performClick()
        // Selecting a derived account closes Accounts itself
        // (AccountsScreen's onSelect calls onBack).
        Thread.sleep(1_000)
        tapNav("Send")
        Thread.sleep(1_500)
        rule.onAllNodesWithTag("watch-only-notice").assertCountEquals(0)
    }
}
