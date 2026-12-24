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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA pass: a FUNDED send review (+ fee sheet) via the
 * local Anvil chain — the mainnet test account currently
 * holds no ETH, so its review cannot be reached there.
 * PR8's proven route: add the network, open its ETH row,
 * drive the send to the review (never confirm).
 */
@OptIn(ExperimentalTestApi::class)
class QA8AnvilReviewTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA8AnvilReviewTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val anvilAccount0 = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"

    private fun passGateIfPresent() {
        if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
            qaSleep(800)
        }
    }

    @Test
    fun fundedSendReviewJourney() {
        qaImport(rule)

        // Add the Anvil network.
        qaTapNav(rule, "Settings")
        qaOpenSettingsSub(rule, "settings-hub-networks")
        rule.onNodeWithTag("net-name").performScrollTo()
        rule.onNodeWithTag("net-name").performTextInput("Anvil Local")
        rule.onNodeWithTag("net-chain-id").performTextInput("31337")
        rule.onNodeWithTag("net-rpc").performTextInput("http://10.0.2.2:8545")
        rule.onNodeWithTag("net-symbol").performTextInput("ETH")
        rule.onNodeWithTag("net-add").performScrollTo()
        rule.onNodeWithTag("net-add").performClick()
        qaSleep(1_500)
        qaTapInAppBack(rule)
        qaTapInAppBack(rule)

        // C4 adaptation: Send tab -> Asset picker -> Anvil Local.
        qaTapNav(rule, "Send")
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Asset"), 20_000)
        qaSleep(2_000)
        rule.onAllNodesWithText("ETH ·", substring = true)[0].performClick()
        qaSleep(2_000)
        runCatching {
            rule.onAllNodes(hasSetTextAction())[0].performTextInput("Anvil")
            qaSleep(2_000)
        }
        runCatching {
            rule.onAllNodes(hasScrollAction())[0]
                .performScrollToNode(hasText("Anvil Local", substring = true))
        }
        qaSleep(1_000)
        rule.onAllNodesWithText("Anvil Local", substring = true)[0].performClick()
        qaSleep(2_000)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)
        qaSave(rule, "qa-10b-send-form-anvil.png")

        rule.onAllNodes(hasSetTextAction())[0].performTextInput(anvilAccount0)
        listOf("keypad-0", "keypad-dot", "keypad-0", "keypad-0", "keypad-1").forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo()
            rule.onNodeWithTag(tag).performClick()
            qaSleep(300)
        }
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        qaSleep(2_500)
        passGateIfPresent()
        qaWaitTextExists(rule, "Send 0.001 ETH", 15_000)
        qaSave(rule, "qa-11b-send-review-anvil.png")

        // Fee sheet from the review's fee line.
        qaRunCatching("QA8AnvilReviewTest.kt:99") {
            rule.onNodeWithTag("send-fee-line").performScrollTo()
            rule.onNodeWithTag("send-fee-line").performClick()
            qaSleep(1_200)
            qaSave(rule, "qa-12b-send-fee-sheet-anvil.png")
        }
    }
}
