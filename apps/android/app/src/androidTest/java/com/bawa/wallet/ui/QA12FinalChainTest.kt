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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA final chain: Widget features end-to-end (all three
 * toggles ON -> hub rows -> Alerts/Gas screens), the
 * remaining Settings sub-screens, the Solana surfaces,
 * and the Activity filters sheet. Every step captured
 * independently; navigation verified by captures.
 */
@OptIn(ExperimentalTestApi::class)
class QA12FinalChainTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA12FinalChainTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /** Open by current IA home: More row / Browser tab /
     *  Settings hub row (via More > Settings). */
    private fun openHub(tag: String) {
        when {
            tag.startsWith("more-") -> qaOpenMoreRow(rule, tag)
            tag.startsWith("nav-") -> {
                rule.onNodeWithTag(tag).performClick(); qaSleep(1_500)
            }
            else -> {
                qaOpenSettingsHub(rule)
                rule.onAllNodes(hasScrollAction())[0]
                    .performScrollToNode(hasTestTag(tag))
                qaSleep(600)
                rule.onNodeWithTag(tag).performClick()
                qaSleep(1_500)
            }
        }
    }

    private fun backToHub() {
        if (!qaTapInAppBack(rule)) qaBack()
        qaSleep(900)
    }

    private fun scrollContainerTo(text: String) {
        qaRunCatching("QA12FinalChainTest.kt:52") {
            rule.onAllNodes(hasScrollAction())[0]
                .performScrollToNode(hasText(text, substring = true))
        }
        qaSleep(700)
    }

    @Test
    fun widgetSettingsSolAndFilters() {
        qaImport(rule)

        // --- Remaining Settings sub-screens ---
        qaRunCatching("QA12FinalChainTest.kt:104") {
            openHub("settings-hub-appearance")
            qaSleep(1_200)
            qaSave(rule, "qa-47-appearance.png")
            backToHub()
        }
        qaRunCatching("QA12FinalChainTest.kt:110") {
            openHub("settings-hub-networks")
            qaSleep(1_500)
            qaSave(rule, "qa-48-networks.png")
            backToHub()
        }
        qaRunCatching("QA12FinalChainTest.kt:116") {
            openHub("more-contacts")
            qaSleep(1_500)
            qaSave(rule, "qa-49-contacts.png")
            backToHub()
        }
        qaRunCatching("QA12FinalChainTest.kt:128") {
            openHub("settings-hub-advanced")
            qaSleep(1_500)
            qaSave(rule, "qa-51-advanced-apikeys.png")
            scrollContainerTo("About")
            qaSave(rule, "qa-52-advanced-about.png")
            backToHub()
        }
        qaRunCatching("QA12FinalChainTest.kt:136") {
            openHub("more-approvals")
            qaSleep(3_000)
            qaSave(rule, "qa-53-approvals.png")
            backToHub()
        }

        // --- Solana surfaces ---
        qaTapNav(rule, "Home")
        qaSleep(1_500)
        qaRunCatching("QA12FinalChainTest.kt:146") {
            qaTapHomeText(rule, "Solana")
            qaSleep(3_000)
            qaSave(rule, "qa-34-sol-detail.png")
            rule.onNodeWithTag("nonevm-send-open").performScrollTo()
            rule.onNodeWithTag("nonevm-send-open").performClick()
            qaSleep(1_800)
            qaSave(rule, "qa-35-sol-send.png")
        }
        qaRunCatching("QA12FinalChainTest.kt:155") {
            qaGoHome(rule)
            qaTapHomeText(rule, "Solana")
            qaSleep(2_000)
            rule.onNodeWithTag("sol-stake-open").performScrollTo()
            rule.onNodeWithTag("sol-stake-open").performClick()
            qaSleep(2_500)
            qaSave(rule, "qa-36-sol-stake.png")
        }

        // --- Activity filters sheet (settled feed) ---
        qaRunCatching("QA12FinalChainTest.kt:166") {
            qaGoHome(rule)
            qaScrollToTagAndTap(rule, "activity-open")
            qaWaitTextExists(rule, "Confirmed", 90_000)
            rule.onNodeWithTag("activity-filters").performClick()
            qaSleep(1_500)
            qaSave(rule, "qa-23-activity-filters.png")
        }
    }
}
