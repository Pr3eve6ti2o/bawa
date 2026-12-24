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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA finals: imported-wallet Home, Discover + sheet,
 * Accounts (+ add/switch), global Search — the classes
 * whose earlier captures were lost with a /tmp wipe.
 */
@OptIn(ExperimentalTestApi::class)
class QA10FinalTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA10FinalTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeDiscoverAccountsSearch() {
        qaImport(rule)
        qaSleep(4_000)
        qaSave(rule, "qa-04b-home-imported-light.png")

        // Discover (Browser tab) + a dapp detail sheet attempt.
        qaRunCatching("QA10FinalTest.kt:41") {
            qaOpenBrowser(rule)
            qaSleep(2_000)
            qaSave(rule, "qa-27-discover.png")
            rule.onNodeWithTag("discover-row-uniswap").performClick()
            qaSleep(3_000)
            qaSave(rule, "qa-28-discover-sheet.png")
            if (!qaTapInAppBack(rule)) qaBack()
            qaSleep(800)
        }

        // Accounts: list, add Account 2, switch to it.
        qaRunCatching("QA10FinalTest.kt:53") {
            qaOpenMoreRow(rule, "more-accounts")
            qaSleep(2_000)
            qaSave(rule, "qa-30-accounts.png")
            qaTapText(rule, "Add wallet")
            qaSleep(1_500)
            qaTapText(rule, "Account 2")
            qaSleep(2_500)
            qaSave(rule, "qa-31-accounts-switched.png")
            if (!qaTapInAppBack(rule)) qaBack()
            qaSleep(800)
        }

        // Global search from Home.
        qaGoHome(rule)
        qaRunCatching("QA10FinalTest.kt:68") {
            rule.onAllNodes(hasSetTextAction())[0].performClick()
            qaSleep(1_200)
            rule.onAllNodes(hasSetTextAction())[0].performTextInput("USDC")
            qaSleep(2_500)
            qaSave(rule, "qa-29-search.png")
        }
    }
}
