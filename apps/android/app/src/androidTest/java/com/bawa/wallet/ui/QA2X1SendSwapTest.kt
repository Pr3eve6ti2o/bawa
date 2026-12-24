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
import androidx.compose.ui.test.hasScrollAction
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
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-X1 fix-up: Send suite + Swap suite (gate handled by tag, no system Back on tab roots). */
@OptIn(ExperimentalTestApi::class)
class QA2X1SendSwapTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2X1SendSwapTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(700)
    }

    private fun gatePresent(): Boolean =
        rule.onAllNodes(hasTestTag("scam-gate-checkbox")).fetchSemanticsNodes().isNotEmpty()

    private fun dismissGate(saveName: String) {
        if (gatePresent()) {
            QA2.save(rule, saveName)
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            QA2.sleep(400)
            rule.onNodeWithTag("scam-gate-confirm").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
        } else {
            QA2.note("gate not present for $saveName")
        }
    }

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
    fun sendAndSwap() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }

        // ---------- SEND ----------
        QA2.step("send-gate") {
            QA2.tapNav(rule, "Send")
            QA2.sleep(1_500)
            dismissGate("45-send-first-gate")
            QA2.save(rule, "12-send-form-empty")
        }
        QA2.step("send-fill") {
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            QA2.note("send fields=${fields.size}")
            if (fields.isNotEmpty()) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA2.VITALIK)
            }
            if (fields.size >= 2) {
                rule.onAllNodes(hasSetTextAction())[1].performTextInput("0.001")
            } else {
                tapDigit("0"); tapDigit("."); tapDigit("0"); tapDigit("0"); tapDigit("1")
            }
            QA2.sleep(800)
            rule.waitForIdle()
            QA2.save(rule, "12b-send-form-filled")
        }
        QA2.step("send-state") {
            QA2.sleep(6_000)
            rule.waitForIdle()
            QA2.save(rule, "12c-send-form-state")
        }
        QA2.step("send-fee-sheet") {
            rule.onNodeWithTag("send-fee-line").performScrollTo()
            rule.onNodeWithTag("send-fee-line").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "12d-send-fee-sheet")
            back()
        }
        QA2.step("batch") {
            rule.onNodeWithTag("send-batch-open").performScrollTo()
            rule.onNodeWithTag("send-batch-open").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "24-batch-form")
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            QA2.note("batch fields=${fields.size}")
            if (fields.size >= 2) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA2.VITALIK)
                rule.onAllNodes(hasSetTextAction())[1].performTextInput("0.001")
            }
            QA2.sleep(800)
            QA2.save(rule, "24b-batch-filled")
            val review = rule.onAllNodesWithText("Review", substring = true)
                .fetchSemanticsNodes()
            if (review.isNotEmpty()) {
                val idx = review.indices.maxByOrNull {
                    rule.onAllNodesWithText("Review", substring = true)
                        .fetchSemanticsNodes()[it].boundsInWindow.center.y
                } ?: 0
                rule.onAllNodesWithText("Review", substring = true)[idx].performClick()
                QA2.sleep(3_500)
                rule.waitForIdle()
                QA2.save(rule, "25-batch-review")
            }
            QA2.tapNav(rule, "Portfolio")
            QA2.sleep(800)
        }

        // ---------- SWAP ----------
        QA2.step("swap-entry") {
            QA2.tapNav(rule, "Swap")
            QA2.sleep(1_500)
            dismissGate("45b-swap-first-gate")
            rule.waitUntilExactlyOneExists(hasTestTag("swap-amount-hero"), 15_000)
            rule.waitForIdle()
            QA2.save(rule, "50-swap-form")
        }
        QA2.step("swap-slippage") {
            rule.onNodeWithTag("swap-slippage-row").performScrollTo()
            rule.onNodeWithTag("swap-slippage-row").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "50b-swap-slippage-sheet")
            back()
            QA2.sleep(600)
        }
        QA2.step("swap-picker") {
            val nodes = rule.onAllNodesWithText("ETH").fetchSemanticsNodes()
            QA2.note("swap ETH nodes=${nodes.size}")
            if (nodes.isNotEmpty()) {
                rule.onAllNodesWithText("ETH")[0].performClick()
                QA2.sleep(1_200)
                rule.waitForIdle()
                QA2.save(rule, "50c-swap-token-picker")
                back()
                QA2.sleep(600)
            }
        }
        QA2.step("swap-over-balance") {
            rule.onNodeWithTag("swap-amount-hero").performClick()
            QA2.sleep(700)
            tapDigit("5")
            QA2.sleep(2_500)
            rule.waitForIdle()
            QA2.save(rule, "51-swap-over-balance")
        }
        QA2.flushLog("X1-send-swap")
    }
}
