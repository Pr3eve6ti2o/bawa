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

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-B: Send (gate, form, states, fee sheet, batch) + Swap (gate, form, sheets). */
@OptIn(ExperimentalTestApi::class)
class QA2BSendSwapTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2BSendSwapTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(700)
    }

    /** Tap a keypad digit: pick the lowest node carrying the digit text. */
    private fun tapDigit(d: String) {
        val nodes = rule.onAllNodesWithText(d).fetchSemanticsNodes()
        if (nodes.isEmpty()) {
            QA2.note("digit $d not found")
            return
        }
        val idx = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.center.y } ?: 0
        rule.onAllNodesWithText(d)[idx].performClick()
        QA2.sleep(250)
    }

    @Test
    fun sendThenSwap() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }

        // ---------- SEND ----------
        QA2.step("send-gate") {
            QA2.tapNav(rule, "Send")
            rule.waitUntilExactlyOneExists(hasText("Before your first"), 15_000)
            rule.waitForIdle()
            QA2.save(rule, "45-send-first-gate")
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
            rule.waitForIdle()
            QA2.save(rule, "12-send-form-empty")
        }
        QA2.step("send-fill") {
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            QA2.note("send text fields=${fields.size}")
            if (fields.isNotEmpty()) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA2.VITALIK)
            }
            QA2.sleep(500)
            // Amount is keypad-driven: tap the amount area then digits 0.001
            tapDigit("0")
            tapDigit(".")
            tapDigit("0")
            tapDigit("0")
            tapDigit("1")
            rule.waitForIdle()
            QA2.save(rule, "12b-send-form-filled")
        }
        QA2.step("send-state-wait") {
            QA2.sleep(6_000)
            rule.waitForIdle()
            QA2.save(rule, "12c-send-form-state")
        }
        QA2.step("send-fee-sheet") {
            rule.onNodeWithTag("send-fee-line").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "12d-send-fee-sheet")
            back()
        }
        QA2.step("batch-open") {
            rule.onNodeWithTag("send-batch-open").performClick()
            rule.waitForIdle()
            QA2.save(rule, "24-batch-form")
        }
        QA2.step("batch-fill-review") {
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            QA2.note("batch text fields=${fields.size}")
            if (fields.size >= 2) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA2.VITALIK)
                rule.onAllNodes(hasSetTextAction())[1].performTextInput("0.001")
            }
            QA2.sleep(800)
            QA2.save(rule, "24b-batch-filled")
            val review = rule.onAllNodesWithText("Review", substring = true).fetchSemanticsNodes()
            if (review.isNotEmpty()) {
                val idx = review.indices.maxByOrNull {
                    rule.onAllNodesWithText("Review", substring = true)
                        .fetchSemanticsNodes()[it].boundsInWindow.center.y
                } ?: 0
                rule.onAllNodesWithText("Review", substring = true)[idx].performClick()
                QA2.sleep(3_000)
                rule.waitForIdle()
                QA2.save(rule, "25-batch-review")
            }
            back()
            QA2.sleep(500)
            back()
        }

        // ---------- SWAP ----------
        QA2.step("swap-gate") {
            QA2.tapNav(rule, "Swap")
            QA2.sleep(1_500)
            rule.waitForIdle()
            QA2.save(rule, "45b-swap-entry")
        }
        QA2.step("swap-form") {
            // First-use gate may need an explicit accept tap.
            val gates = rule.onAllNodesWithText("I understand", substring = true)
                .fetchSemanticsNodes()
            if (gates.isNotEmpty()) {
                rule.onAllNodesWithText("I understand", substring = true)[0].performClick()
                QA2.sleep(1_000)
            }
            rule.waitUntilExactlyOneExists(hasTestTag("swap-amount-hero"), 15_000)
            rule.waitForIdle()
            QA2.save(rule, "50-swap-form")
        }
        QA2.step("swap-slippage-sheet") {
            rule.onNodeWithTag("swap-slippage-row").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "50b-swap-slippage-sheet")
            back()
        }
        QA2.step("swap-picker") {
            // The from-token selector: the topmost ETH-labelled selector.
            val nodes = rule.onAllNodesWithText("ETH").fetchSemanticsNodes()
            QA2.note("swap ETH nodes=${nodes.size}")
            if (nodes.isNotEmpty()) {
                rule.onAllNodesWithText("ETH")[0].performClick()
                QA2.sleep(1_200)
                rule.waitForIdle()
                QA2.save(rule, "50c-swap-token-picker")
                back()
            }
        }
        QA2.step("swap-over-balance") {
            rule.onNodeWithTag("swap-amount-hero").performClick()
            QA2.sleep(600)
            tapDigit("5")
            QA2.sleep(2_500)
            rule.waitForIdle()
            QA2.save(rule, "51-swap-over-balance")
        }
        QA2.flushLog("B-send-swap")
    }
}
