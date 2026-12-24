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
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA pass: token detail (light, scrolled, dark), Send form +
 * review (+ fee sheet, + dark review), Swap form + review +
 * slippage + token picker, Receive list + coin page, Scan.
 */
@OptIn(ExperimentalTestApi::class)
class QA2MoneyFlowsTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA2MoneyFlowsTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun openEthDetail() {
        // The ETH row sits below the fold in the
        // value-sorted list (run 7's diagnostic: only
        // Arbitrum/Avalanche/Base composed at the top),
        // so poll-based waits never see it. Scroll the
        // list to the row instead, retrying while the
        // list loads (and re-unlocking if auto-lock hit).
        qaWaitTextExists(rule, "assets", 60_000, substring = true)
        var opened = false
        repeat(5) {
            if (opened) return@repeat
            qaRunCatching("QA2MoneyFlowsTest.kt:49") {
                qaTapHomeText(rule, "Ethereum")
                opened = true
            }
            if (!opened) {
                qaUnlockIfLocked(rule)
                qaSleep(4_000)
            }
        }
        if (!opened) {
            qaRunCatching("QA2MoneyFlowsTest.kt:59") { qaSave(rule, "qa-00-home-state-diagnostic.png") }
            throw AssertionError("ETH row could not be scrolled to")
        }
        rule.waitUntilExactlyOneExists(hasText("Your position"), 20_000)
        qaSleep(3_500)
    }

    private fun fillSendForm() {
        // Via the Send tab (the token page's own Send
        // action proved ambiguous to tap in the harness).
        qaTapNav(rule, "Send")
        qaSleep(1_500)
        qaRunCatching("QA2MoneyFlowsTest.kt:71") {
            if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                rule.onNodeWithTag("scam-gate-confirm").performClick()
                qaSleep(800)
            }
        }
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA_VITALIK)
        qaSleep(600)
        listOf("keypad-0", "keypad-dot", "keypad-0", "keypad-0", "keypad-0", "keypad-1").forEach { tag ->
            rule.onNodeWithTag(tag).performScrollTo()
            rule.onNodeWithTag(tag).performClick()
            qaSleep(300)
        }
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        qaSleep(2_500)
        qaRunCatching("QA2MoneyFlowsTest.kt:89") {
            if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                rule.onNodeWithTag("scam-gate-confirm").performClick()
                qaSleep(1_500)
            }
        }
    }

    @Test
    fun moneyFlowsJourney() {
        qaImport(rule)

        // Token detail (light) + scrolled to the security section.
        openEthDetail()
        qaSave(rule, "qa-08-token-detail-light.png")
        qaRunCatching("QA2MoneyFlowsTest.kt:105") { rule.onNodeWithText("Security").performScrollTo() }
        qaSleep(1_200)
        qaSave(rule, "qa-09-token-detail-scrolled.png")
        qaRunCatching("QA2MoneyFlowsTest.kt:108") { rule.onNodeWithText("Your position").performScrollTo() }
        qaSleep(600)

        // Send form + review (light).
        fillSendForm()
        qaSave(rule, "qa-11-send-review-light.png")
        qaRunCatching("QA2MoneyFlowsTest.kt:114") {
            rule.onNodeWithTag("send-fee-line").performScrollTo()
            rule.onNodeWithTag("send-fee-line").performClick()
            qaSleep(1_200)
            qaSave(rule, "qa-12-send-fee-sheet.png")
            qaBack()
        }
        qaBack() // leave review -> form
        qaSave(rule, "qa-10-send-form.png")
        qaGoHome(rule)

        // Swap: form, slippage sheet, token picker, quote/review.
        qaUnlockIfLocked(rule)
        qaTapNav(rule, "Swap")
        qaRunCatching("QA2MoneyFlowsTest.kt:128") {
            if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                rule.onNodeWithTag("scam-gate-confirm").performClick()
                qaSleep(800)
            }
        }
        qaSleep(2_000)
        qaSave(rule, "qa-13-swap-form.png")
        qaRunCatching("QA2MoneyFlowsTest.kt:137") {
            rule.onNodeWithTag("swap-slippage-row").performScrollTo()
            rule.onNodeWithTag("swap-slippage-row").performClick()
            qaSleep(1_200)
            qaSave(rule, "qa-15-swap-slippage-sheet.png")
            qaBack()
        }
        qaRunCatching("QA2MoneyFlowsTest.kt:144") {
            qaTapText(rule, "ETH")
            qaSleep(1_500)
            qaSave(rule, "qa-16-swap-token-picker.png")
            qaBack()
        }
        qaRunCatching("QA2MoneyFlowsTest.kt:150") {
            listOf("keypad-0", "keypad-dot", "keypad-0", "keypad-0", "keypad-0", "keypad-1").forEach { tag ->
                if (onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) {
                    rule.onNodeWithTag(tag).performClick()
                    qaSleep(300)
                }
            }
            if (rule.onAllNodesWithText("Get quote").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithText("Get quote").performClick()
                qaWaitForAnyText(rule, listOf("Review", "You receive", "couldn't", "failed", "Error"), 15_000)
            }
        }
        qaSave(rule, "qa-14-swap-review.png")

        // Receive: list + ETH coin page.
        qaUnlockIfLocked(rule)
        qaTapNav(rule, "Receive")
        qaSleep(2_000)
        qaSave(rule, "qa-17-receive-list.png")
        qaRunCatching("QA2MoneyFlowsTest.kt:169") {
            qaTapText(rule, "Ethereum")
            qaSleep(2_500)
            qaSave(rule, "qa-18-receive-eth.png")
            qaBack()
        }

        // Scan (from the Home hero button).
        qaUnlockIfLocked(rule)
        qaTapNav(rule, "Portfolio")
        qaRunCatching("QA2MoneyFlowsTest.kt:179") {
            rule.onNodeWithTag("hero-scan").performClick()
            qaSleep(2_500)
            qaSave(rule, "qa-19-scan.png")
            qaBack()
        }

        // Dark: token detail + send review.
        qaTapNav(rule, "Settings")
        qaOpenSettingsSub(rule, "settings-hub-appearance")
        qaRunCatching("QA2MoneyFlowsTest.kt:189") {
            rule.onNodeWithText("Appearance: System").performClick()
            qaSleep(600)
            rule.onNodeWithText("Dark").performClick()
        }
        qaSleep(800)
        qaTapNav(rule, "Portfolio")
        openEthDetail()
        qaSave(rule, "qa-20-token-detail-dark.png")
        fillSendForm()
        qaSave(rule, "qa-21-send-review-dark.png")
    }

    private fun onAllNodesWithTag(tag: String) =
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag))

    private fun onAllNodesWithText(text: String) =
        rule.onAllNodes(androidx.compose.ui.test.hasText(text))
}
