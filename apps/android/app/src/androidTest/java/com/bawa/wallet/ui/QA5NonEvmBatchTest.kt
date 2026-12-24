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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA pass: BTC detail + send form, SOL detail + send + stake, Batch send form + review. */
@OptIn(ExperimentalTestApi::class)
class QA5NonEvmBatchTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA5NonEvmBatchTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun nonEvmAndBatchJourney() {
        qaImport(rule)

        // BTC detail + send form.
        qaRunCatching("QA5NonEvmBatchTest.kt:35") {
            qaTapHomeText(rule, "Bitcoin")
            qaSleep(3_000)
            qaSave(rule, "qa-32-btc-detail.png")
            rule.onNodeWithTag("nonevm-send-open").performScrollTo()
            rule.onNodeWithTag("nonevm-send-open").performClick()
            qaSleep(1_800)
            qaSave(rule, "qa-33-btc-send.png")
        }
        qaGoHome(rule)

        // SOL detail + send form + stake.
        qaRunCatching("QA5NonEvmBatchTest.kt:47") {
            qaTapHomeText(rule, "Solana")
            qaSleep(3_000)
            qaSave(rule, "qa-34-sol-detail.png")
            rule.onNodeWithTag("nonevm-send-open").performScrollTo()
            rule.onNodeWithTag("nonevm-send-open").performClick()
            qaSleep(1_800)
            qaSave(rule, "qa-35-sol-send.png")
        }
        qaGoHome(rule)
        qaRunCatching("QA5NonEvmBatchTest.kt:57") {
            qaTapHomeText(rule, "Solana")
            qaSleep(2_000)
            rule.onNodeWithTag("sol-stake-open").performScrollTo()
            rule.onNodeWithTag("sol-stake-open").performClick()
            qaSleep(2_500)
            qaSave(rule, "qa-36-sol-stake.png")
        }
        qaGoHome(rule)

        // Batch send: two legs + review.
        qaTapNav(rule, "Send")
        qaSleep(1_500)
        qaRunCatching("QA5NonEvmBatchTest.kt:70") {
            if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                rule.onNodeWithTag("scam-gate-confirm").performClick()
                qaSleep(800)
            }
        }
        qaRunCatching("QA5NonEvmBatchTest.kt:77") {
            rule.onNodeWithTag("send-batch-open").performScrollTo()
            rule.onNodeWithTag("send-batch-open").performClick()
            qaSleep(1_500)
            qaSave(rule, "qa-37-batch-form.png")
            rule.onNodeWithTag("batch-recipient-0").performTextInput(QA_VITALIK)
            rule.onNodeWithTag("batch-amount-0").performTextInput("0.001")
            rule.onNodeWithTag("batch-add-leg").performScrollTo()
            rule.onNodeWithTag("batch-add-leg").performClick()
            qaSleep(800)
            rule.onNodeWithTag("batch-recipient-1").performTextInput(QA_VITALIK)
            rule.onNodeWithTag("batch-amount-1").performTextInput("0.002")
            rule.onNodeWithTag("batch-review").performScrollTo()
            rule.onNodeWithTag("batch-review").performClick()
            // Preparing a batch validates every leg; give
            // it time to reach the review (or its error
            // state on this empty account) before capturing.
            qaSleep(9_000)
            qaSave(rule, "qa-38-batch-review.png")
        }
    }
}
