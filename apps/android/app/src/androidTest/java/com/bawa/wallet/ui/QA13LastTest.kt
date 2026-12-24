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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA last gaps, kept brisk with re-unlock checks
 * between blocks (auto-lock is 2 minutes and killed
 * two earlier SOL attempts mid-journey): Solana
 * surfaces, Swap (form, slippage, token picker),
 * Receive (list + coin page), Scan, dark token detail.
 */
@OptIn(ExperimentalTestApi::class)
class QA13LastTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA13LastTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun solSwapReceiveScanDark() {
        qaImport(rule)

        // --- Solana first, while the session is fresh ---
        qaRunCatching("QA13LastTest.kt:42") {
            qaTapHomeText(rule, "Solana")
            qaSleep(3_000)
            qaSave(rule, "qa-34-sol-detail.png")
            rule.onNodeWithTag("nonevm-send-open").performScrollTo()
            rule.onNodeWithTag("nonevm-send-open").performClick()
            qaSleep(1_800)
            qaSave(rule, "qa-35-sol-send.png")
        }
        qaUnlockIfLocked(rule)
        qaRunCatching("QA13LastTest.kt:52") {
            qaGoHome(rule)
            qaTapHomeText(rule, "Solana")
            qaSleep(2_000)
            rule.onNodeWithTag("sol-stake-open").performScrollTo()
            rule.onNodeWithTag("sol-stake-open").performClick()
            qaSleep(2_500)
            qaSave(rule, "qa-36-sol-stake.png")
        }
        qaUnlockIfLocked(rule)
        qaGoHome(rule)

        // --- Swap: form, slippage sheet, token picker ---
        qaRunCatching("QA13LastTest.kt:65") {
            qaTapNav(rule, "Swap")
            qaSleep(2_500)
            qaSave(rule, "qa-13-swap-form.png")
            qaRunCatching("QA13LastTest.kt:69") {
                rule.onNodeWithTag("swap-slippage-row").performScrollTo()
                rule.onNodeWithTag("swap-slippage-row").performClick()
                qaSleep(1_200)
                qaSave(rule, "qa-15-slippage-sheet.png")
                qaBack()
                qaSleep(800)
            }
            qaRunCatching("QA13LastTest.kt:77") {
                qaTapText(rule, "ETH")
                qaSleep(1_500)
                qaSave(rule, "qa-16-token-picker.png")
                qaBack()
                qaSleep(800)
            }
            qaRunCatching("QA13LastTest.kt:84") {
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
            }
            qaSave(rule, "qa-14-swap-review.png")
        }
        qaUnlockIfLocked(rule)

        // --- Receive: list + ETH coin page ---
        qaRunCatching("QA13LastTest.kt:102") {
            qaTapNav(rule, "Receive")
            qaSleep(2_500)
            qaSave(rule, "qa-17-receive-list.png")
            qaTapText(rule, "Ethereum")
            qaSleep(2_000)
            qaSave(rule, "qa-18-receive-eth.png")
            qaBack()
            qaSleep(800)
        }
        qaUnlockIfLocked(rule)

        // --- Scan from the Home hero ---
        qaRunCatching("QA13LastTest.kt:115") {
            qaGoHome(rule)
            rule.onNodeWithTag("hero-scan").performClick()
            qaSleep(2_500)
            qaSave(rule, "qa-19-scan.png")
            qaBack()
            qaSleep(800)
        }
        qaUnlockIfLocked(rule)

        // --- Dark token detail ---
        qaRunCatching("QA13LastTest.kt:126") {
            qaTapNav(rule, "Settings")
            qaOpenSettingsSub(rule, "settings-hub-appearance")
            qaRunCatching("QA13LastTest.kt:129") {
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
