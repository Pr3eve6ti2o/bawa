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

/** QA pass: DApps/Discover + detail sheet, global Search, Accounts + switch. */
@OptIn(ExperimentalTestApi::class)
class QA4DiscoverAccountsTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA4DiscoverAccountsTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun discoverSearchAccountsJourney() {
        qaImport(rule)

        // Discover is the Browser tab (current IA).
        qaOpenBrowser(rule)
        qaSleep(2_500)
        qaSave(rule, "qa-27-discover.png")
        qaRunCatching("QA4DiscoverAccountsTest.kt:38") {
            rule.onNodeWithTag("discover-row-uniswap").performScrollTo()
            rule.onNodeWithTag("discover-row-uniswap").performClick()
            qaSleep(3_000)
            qaSave(rule, "qa-28-discover-detail-sheet.png")
            qaBack()
        }
        // Global search from Home.
        qaTapNav(rule, "Home")
        qaRunCatching("QA4DiscoverAccountsTest.kt:49") {
            rule.onNodeWithTag("global-search-entry").performClick()
            qaSleep(1_500)
            qaRunCatching("QA4DiscoverAccountsTest.kt:52") {
                rule.onNodeWithTag("global-search-field").performTextInput("USDC")
                qaSleep(2_000)
            }
            qaSave(rule, "qa-29-search.png")
            qaBack()
        }

        // Accounts via More (current IA), add an
        // account, switch to it.
        qaRunCatching("QA4DiscoverAccountsTest.kt:63") {
            qaOpenMoreRow(rule, "more-accounts")
            qaSleep(1_800)
            qaSave(rule, "qa-30-accounts.png")
            qaRunCatching("QA4DiscoverAccountsTest.kt:67") {
                rule.onNodeWithTag("account-add").performClick()
                qaSleep(1_800)
            }
            qaRunCatching("QA4DiscoverAccountsTest.kt:71") {
                rule.onNodeWithTag("account-row-1").performClick()
                qaSleep(2_000)
            }
            qaSave(rule, "qa-31-accounts-switched.png")
        }
    }
}
