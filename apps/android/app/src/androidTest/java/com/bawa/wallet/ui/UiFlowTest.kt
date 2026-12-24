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

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/**
 * On-device UI flow (B11 exit): import the standard test mnemonic ->
 * set password -> portfolio renders the derived account -> Receive shows
 * the full address + QR. Runs against the real app and real WalletCore.
 */
@OptIn(ExperimentalTestApi::class)
class UiFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val expectedAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    @Test
    fun importToPortfolioToReceive() {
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

        // Portfolio renders from real state: total + shortened account address.
        rule.waitForHomeTotal(20_000)
        // (VM verification fix, 4 Dec: DU-1 removed the hero's
        // copy pill, which carried the longer "0xF278cF59…"
        // shortening; the account chip's shortening is
        // take(6)…takeLast(4). The assertion follows the chip.)
        rule.onNodeWithText("0xF278…1cdb", substring = true).assertIsDisplayed()

        // Receive tab shows the full derived address. "Receive" also labels
        // a portfolio action button; the bottom-nav item is the lowest node.
        val receiveNodes = rule.onAllNodesWithText("Receive").fetchSemanticsNodes()
        val navIndex = receiveNodes.indices.maxByOrNull {
            receiveNodes[it].boundsInWindow.bottom
        } ?: 0
        rule.onAllNodesWithText("Receive")[navIndex].performClick()
        // G31d adaptation (recorded): the Receive tab is now
        // asset-first (U16) — the unified list opens first, and
        // tapping the Ethereum row lands on the shipped receive
        // path for that asset.
        rule.waitUntilExactlyOneExists(hasTestTag("receive-asset-evm-1-native"), 10_000)
        rule.onNodeWithTag("receive-asset-evm-1-native").performClick()
        // G15: Receive shows the full address as a grouped-chunk
        // AddressBlock (the shortened copy pill is gone); tapping
        // the block opens the sheet with the full address + Copy.
        val groupedText = com.bawa.wallet.ui.AddressFormat.grouped(expectedAddress)
        rule.waitUntilExactlyOneExists(hasText(groupedText), 10_000)
        rule.onNodeWithText(groupedText).assertIsDisplayed()
    }
}
