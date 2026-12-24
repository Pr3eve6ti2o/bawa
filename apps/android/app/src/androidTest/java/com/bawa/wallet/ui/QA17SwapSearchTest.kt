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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
 * QA final: the swap flow past its first-use gate,
 * and the SOL surfaces via the global search route.
 * Every step is individually guarded and saves as it
 * goes, so a single failure cannot void the run.
 */
@OptIn(ExperimentalTestApi::class)
class QA17SwapSearchTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA17SwapSearchTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun swapGateFormSheetsAndSolViaSearch() {
        qaImport(rule)
        qaSleep(5_000)
        qaSave(rule, "qa-00-sanity-home.png")

        // --- Swap: dismiss the first-use gate, then form/sheets ---
        qaRunCatching("QA17SwapSearchTest.kt:45") {
            qaTapNav(rule, "Swap")
            qaSleep(2_000)
            if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("scam-gate-checkbox").performClick()
                qaSleep(500)
                rule.onNodeWithTag("scam-gate-confirm").performClick()
                qaSleep(2_000)
            }
            qaSave(rule, "qa-13-swap-form.png")
        }
        qaRunCatching("QA17SwapSearchTest.kt:56") {
            rule.onNodeWithTag("swap-slippage-row").performScrollTo()
            rule.onNodeWithTag("swap-slippage-row").performClick()
            qaSleep(1_200)
            qaSave(rule, "qa-15-slippage-sheet.png")
            qaBack()
            qaSleep(800)
        }
        qaRunCatching("QA17SwapSearchTest.kt:64") {
            qaTapText(rule, "ETH")
            qaSleep(1_500)
            qaSave(rule, "qa-16-token-picker.png")
            qaBack()
            qaSleep(800)
        }
        qaRunCatching("QA17SwapSearchTest.kt:71") {
            listOf("keypad-0", "keypad-dot", "keypad-0", "keypad-0", "keypad-0", "keypad-1")
                .forEach { tag ->
                    if (rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()) {
                        rule.onNodeWithTag(tag).performClick()
                        qaSleep(300)
                    }
                }
            if (rule.onAllNodesWithText("Get quote").fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithText("Get quote").performClick()
                qaWaitForAnyText(rule, listOf("Review", "You receive", "couldn't", "failed", "Error"), 15_000)
            }
            qaSave(rule, "qa-14-swap-review.png")
        }
        qaUnlockIfLocked(rule)

        // --- Global search -> Solana ---
        var solOpened = false
        qaRunCatching("QA17SwapSearchTest.kt:89") {
            qaGoHome(rule)
            qaTapText(rule, "Search tokens, activity, contacts...")
            qaSleep(1_500)
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            if (fields.isNotEmpty()) {
                rule.onAllNodes(hasSetTextAction())[0].performClick()
                qaSleep(600)
                rule.onAllNodes(hasSetTextAction())[0].performTextInput("Solana")
                qaSleep(2_000)
            }
            qaSave(rule, "qa-29b-search-solana.png")
            qaTapText(rule, "Solana")
            qaSleep(3_000)
            solOpened = true
            qaSave(rule, "qa-34-sol-detail.png")
        }
        if (solOpened) {
            qaRunCatching("QA17SwapSearchTest.kt:107") {
                rule.onNodeWithTag("nonevm-send-open").performScrollTo()
                rule.onNodeWithTag("nonevm-send-open").performClick()
                qaSleep(1_800)
                qaSave(rule, "qa-35-sol-send.png")
                if (!qaTapInAppBack(rule)) qaBack()
                qaSleep(800)
            }
            qaRunCatching("QA17SwapSearchTest.kt:115") {
                rule.onNodeWithTag("sol-stake-open").performScrollTo()
                rule.onNodeWithTag("sol-stake-open").performClick()
                qaSleep(2_500)
                qaSave(rule, "qa-36-sol-stake.png")
            }
        }
        qaUnlockIfLocked(rule)

        // --- Dark token detail ---
        qaRunCatching("QA17SwapSearchTest.kt:125") {
            qaGoHome(rule)
            qaTapNav(rule, "Settings")
            qaOpenSettingsSub(rule, "settings-hub-appearance")
            qaRunCatching("QA17SwapSearchTest.kt:129") {
                rule.onNodeWithText("Appearance: System").performClick()
                qaSleep(600)
                rule.onNodeWithText("Dark").performClick()
            }
            qaSleep(1_000)
            if (!qaTapInAppBack(rule)) qaBack()
            qaTapNav(rule, "Portfolio")
            qaSleep(1_500)
            qaTapHomeText(rule, "Ethereum")
            qaSleep(3_500)
            qaSave(rule, "qa-20-token-detail-dark.png")
        }
    }
}
