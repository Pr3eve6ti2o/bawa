package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

// F5 (DL-209): split from AUDFBatchATest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.BatchRunner
import com.bawa.wallet.send.ConfirmationOutcome
import com.bawa.wallet.send.BatchScreenPresentation
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ReceiptInfo
import com.bawa.wallet.send.RecipientProbeResult
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.NonEvmRowContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * AUDF batch A (2026-12 re-audit fixes): the instrumented
 * evidence for AUD-001, AUD-002, AUD-005, AUD-006, AUD-007 and
 * AUD-016. The pure rules are JVM-pinned (BatchSendPolicyTest,
 * NonEvmRefreshPolicyTest, SolanaEncodingTest);
 * these classes prove the surfaces and the on-chain behaviour.
 * Harness compositions are labelled as such — they are not
 * real-app captures.
 *
 * AUD-002: the runner's timeout outcome, driven directly.
 *
 * AUD-001: the real-app ownership drive. Imports the test
 * wallet, adds Account 2 (which becomes current), and proves
 * the SOL detail then shows ACCOUNT 2's derived address —
 * the rows on screen belong to the account on screen. The
 * mid-refresh race itself is not deterministically timeable
 * from the UI; the publish guard is JVM-pinned in
 * NonEvmRefreshPolicyTest, and this drive proves the
 * steady-state ownership the guard protects.
 */
@OptIn(ExperimentalTestApi::class)
class AUDFNonEvmOwnershipTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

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
    fun afterSwitchingAccountsTheSolanaRowsBelongToTheNewAccount() {
        importWallet()
        val sol0 = KeyEngine.solAddress(SeedMaterial(mnemonic), 0)
        val sol1 = KeyEngine.solAddress(SeedMaterial(mnemonic), 1)
        assertTrue("derived SOL addresses differ per account", sol0 != sol1)

        // Add Account 2 — it becomes the current account.
        rule.onNodeWithTag("account-chip").performClick()
        rule.waitUntilExactlyOneExists(hasText("Accounts"), 10_000)
        // DS-7 VM verification (recorded in
        // branches/DS-7-browsing.md): the add itself works,
        // but DS-7's card stack renders the new account's
        // name as well as the list row, so "Account 2" now
        // matches TWO nodes and an exactly-one wait can
        // never be satisfied (probe count = 2). The gate
        // becomes at-least-one; every assertion after it is
        // unchanged. The scroll-first click is kept — the
        // stack did push the button toward the fold.
        rule.onNodeWithTag("account-add").performScrollTo()
        rule.onNodeWithTag("account-add").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Account 2", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("← Portfolio").performClick()
        rule.waitForHomeTotal(20_000)
        // Let the new account's non-EVM refresh land.
        Thread.sleep(4_000)

        // G3's small-balance partition: every Account 2 balance
        // is zero, so its rows sit in the collapsed small-
        // balances group — expand it before searching (test
        // adaptation recorded in AUDF-A's branch file; the
        // shipped partition predates this test and is pinned
        // by the G3 suite).
        runCatching {
            rule.onAllNodes(hasScrollAction())[0]
                .performScrollToNode(hasTestTag("home-small-balances"))
        }
        if (rule.onAllNodesWithTag("home-small-balances")
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.onNodeWithTag("home-small-balances").performClick()
            Thread.sleep(500)
        }

        // Open the Solana row and read the address it carries.
        var found = rule.onAllNodesWithText("Solana").fetchSemanticsNodes().isNotEmpty()
        var tries = 0
        while (!found && tries < 6) {
            val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(hasScrollAction())[i]
                        .performScrollToNode(hasText("Solana"))
                }
                if (rule.onAllNodesWithText("Solana").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    break
                }
            }
            tries++
        }
        assertTrue("Solana row never appeared", found)
        rule.onAllNodesWithText("Solana")[0].performClick()
        rule.waitUntilExactlyOneExists(hasText("Your SOL address", substring = true), 15_000)
        rule.onNodeWithTag("address-block").performClick()
        // The address sheet shows the full unspaced address:
        // it must be Account 2's, and Account 1's must be gone.
        rule.waitUntilExactlyOneExists(hasText(sol1), 15_000)
        rule.onNodeWithText(sol0).assertDoesNotExist()
    }
}
