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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA top-ups in ONE session (a second @Test would find
 * the wallet already created and qaImport would fail):
 * settled Activity (feed, tx detail, filters), settled
 * Positions, the Discover detail sheet, and the Widget
 * toggle -> hub-row chain with diagnostics.
 */
@OptIn(ExperimentalTestApi::class)
class QA9TopUpTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA9TopUpTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /**
     * Open a destination by its current IA home: More rows
     * and the Browser tab directly, hub rows via the hub
     * (scroll first — rows below the fold are uncomposed).
     */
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
        qaSleep(800)
    }

    @Test
    fun settledFeedsSheetsAndWidgetChain() {
        qaImport(rule)

        // --- Activity, waited to a settled state ---
        qaRunCatching("QA9TopUpTest.kt:61") { qaScrollToTagAndTap(rule, "activity-open") }
        // The feed took >12 s and <~90 s to settle in
        // earlier runs; poll for a settled row marker.
        qaWaitTextExists(rule, "Confirmed", 90_000)
        qaSave(rule, "qa-22b-activity-settled.png")

        // First real row -> transaction detail.
        qaRunCatching("QA9TopUpTest.kt:68") {
            rule.onRoot().performTouchInput {
                click(Offset(center.x, center.y * 0.72f))
            }
        }
        qaSleep(2_500)
        val detail = runCatching {
            rule.onNodeWithTag("activity-detail-spine").fetchSemanticsNode() != null
        }.getOrDefault(false)
        if (detail) {
            qaSave(rule, "qa-24-tx-detail.png")
            qaBack()
            qaSleep(1_000)
        }

        // Filters sheet.
        qaRunCatching("QA9TopUpTest.kt:84") {
            rule.onNodeWithTag("activity-filters").performClick()
            qaSleep(1_500)
            qaSave(rule, "qa-23-activity-filters.png")
            qaBack()
            qaSleep(800)
        }
        qaGoHome(rule)

        // --- Positions, settled ---
        qaRunCatching("QA9TopUpTest.kt:94") { qaScrollToTagAndTap(rule, "positions-open") }
        // DL-211: the condition wait below is the settle;
        // the fixed 15s sleep before it is gone.
        qaWaitTextExists(rule, "Couldn't", 35_000, substring = true)
        qaSave(rule, "qa-25b-positions-settled.png")
        qaGoHome(rule)

        // --- Discover detail sheet state (Browser tab) ---
        qaRunCatching("QA9TopUpTest.kt:102") {
            qaOpenBrowser(rule)
            qaSleep(1_500)
            rule.onNodeWithTag("discover-row-uniswap").performClick()
            qaSleep(3_000)
            qaSave(rule, "qa-28-discover-sheet.png")
            backToHub()
        }

        // --- Widget toggles -> hub rows ---



        qaRunCatching("QA9TopUpTest.kt:147") {
            openHub("settings-hub-appearance")
            qaSleep(1_200)
            qaSave(rule, "qa-47-appearance.png")
            backToHub()
        }
        qaRunCatching("QA9TopUpTest.kt:153") {
            openHub("settings-hub-networks")
            qaSleep(1_500)
            qaSave(rule, "qa-48-networks.png")
            backToHub()
        }
        qaRunCatching("QA9TopUpTest.kt:159") {
            openHub("more-contacts")
            qaSleep(1_500)
            qaSave(rule, "qa-49-contacts.png")
            backToHub()
        }
        qaRunCatching("QA9TopUpTest.kt:171") {
            openHub("settings-hub-advanced")
            qaSleep(1_500)
            qaSave(rule, "qa-51-advanced-apikeys.png")
            backToHub()
        }
        qaRunCatching("QA9TopUpTest.kt:177") {
            openHub("more-approvals")
            qaSleep(3_000)
            qaSave(rule, "qa-53-approvals.png")
            backToHub()
        }
    }
}
