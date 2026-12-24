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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA last surfaces: Solana detail/send/stake via the
 * global search entry (tag global-search-entry; the
 * home list's live re-sorting defeated scroll-and-tap
 * in four earlier classes), then Scan LAST because
 * opening the scanner leaves the compose session.
 */
@OptIn(ExperimentalTestApi::class)
class QA18SolScanTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA18SolScanTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun solViaSearchThenScan() {
        qaImport(rule)
        qaSleep(5_000)

        var solOpened = false
        qaRunCatching("QA18SolScanTest.kt:41") {
            rule.onNodeWithTag("global-search-entry").performClick()
            qaSleep(1_800)
            rule.onNodeWithTag("global-search-field").performClick()
            qaSleep(600)
            rule.onNodeWithTag("global-search-field").performTextInput("Solana")
            qaSleep(2_200)
            qaSave(rule, "qa-29b-search-solana.png")
            qaTapText(rule, "Solana")
            qaSleep(3_000)
            solOpened = true
            qaSave(rule, "qa-34-sol-detail.png")
        }
        if (solOpened) {
            qaRunCatching("QA18SolScanTest.kt:55") {
                rule.onNodeWithTag("nonevm-send-open").performScrollTo()
                rule.onNodeWithTag("nonevm-send-open").performClick()
                qaSleep(1_800)
                qaSave(rule, "qa-35-sol-send.png")
                if (!qaTapInAppBack(rule)) qaBack()
                qaSleep(800)
            }
            qaRunCatching("QA18SolScanTest.kt:63") {
                rule.onNodeWithTag("sol-stake-open").performScrollTo()
                rule.onNodeWithTag("sol-stake-open").performClick()
                qaSleep(2_500)
                qaSave(rule, "qa-36-sol-stake.png")
                if (!qaTapInAppBack(rule)) qaBack()
                qaSleep(800)
            }
        }
        qaUnlockIfLocked(rule)

        // Scan LAST: it leaves the compose session.
        qaRunCatching("QA18SolScanTest.kt:75") {
            qaGoHome(rule)
            rule.onNodeWithTag("hero-scan").performClick()
            qaSleep(2_500)
            qaSave(rule, "qa-19-scan.png")
        }
    }
}
