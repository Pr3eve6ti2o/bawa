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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA last pieces via the global-search route (the
 * Home list's live re-sorting kept moving the SOL
 * row away from scroll-and-tap attempts): Solana
 * detail/send/stake, the search surface itself, and
 * the dark token detail.
 */
@OptIn(ExperimentalTestApi::class)
class QA16SearchRouteTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA16SearchRouteTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun searchAndTap(query: String) {
        rule.onAllNodes(hasSetTextAction())[0].performClick()
        qaSleep(1_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(query)
        qaSleep(2_000)
    }

    @Test
    fun solViaSearchAndDarkToken() {
        qaImport(rule)
        qaSleep(6_000)

        // Search surface + Solana via the result row.
        qaRunCatching("QA16SearchRouteTest.kt:50") {
            searchAndTap("Solana")
            qaSave(rule, "qa-29b-search-solana.png")
            qaTapText(rule, "Solana")
            qaSleep(3_000)
            qaSave(rule, "qa-34-sol-detail.png")
            rule.onNodeWithTag("nonevm-send-open").performScrollTo()
            rule.onNodeWithTag("nonevm-send-open").performClick()
            qaSleep(1_800)
            qaSave(rule, "qa-35-sol-send.png")
            if (!qaTapInAppBack(rule)) qaBack()
            qaSleep(800)
            qaRunCatching("QA16SearchRouteTest.kt:62") {
                rule.onNodeWithTag("sol-stake-open").performScrollTo()
                rule.onNodeWithTag("sol-stake-open").performClick()
                qaSleep(2_500)
                qaSave(rule, "qa-36-sol-stake.png")
            }
        }
        qaUnlockIfLocked(rule)

        // Dark token detail (QA1's proven route).
        qaRunCatching("QA16SearchRouteTest.kt:72") {
            qaGoHome(rule)
            qaTapNav(rule, "Settings")
            qaOpenSettingsSub(rule, "settings-hub-appearance")
            qaRunCatching("QA16SearchRouteTest.kt:76") {
                rule.onNodeWithText("Appearance: System").performClick()
                qaSleep(600)
                rule.onNodeWithText("Dark").performClick()
            }
            qaSleep(1_000)
            if (!qaTapInAppBack(rule)) qaBack()
            qaTapNav(rule, "Portfolio")
            qaSleep(1_500)
            searchAndTap("Ethereum")
            qaTapText(rule, "Ethereum")
            qaSleep(3_500)
            qaSave(rule, "qa-20-token-detail-dark.png")
        }
    }
}
