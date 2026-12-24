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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-Z: dark theme via the "Appearance: <mode>" pill + dropdown. */
@OptIn(ExperimentalTestApi::class)
class QA2ZThemeTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2ZThemeTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun inAppBack() {
        val n = rule.onAllNodesWithText("← Back").fetchSemanticsNodes()
        if (n.isNotEmpty()) {
            rule.onAllNodesWithText("← Back")[0].performClick()
            QA2.sleep(900)
        }
    }

    private fun pickTheme(option: String) {
        val pill = rule.onAllNodesWithText("Appearance:", substring = true)
            .fetchSemanticsNodes()
        QA2.note("theme pill nodes=${pill.size}")
        if (pill.isEmpty()) return
        rule.onAllNodesWithText("Appearance:", substring = true)[0].performClick()
        QA2.sleep(1_100)
        QA2.save(rule, "36c-theme-menu-open")
        val opt = rule.onAllNodesWithText(option).fetchSemanticsNodes()
        QA2.note("theme option $option nodes=${opt.size}")
        if (opt.isNotEmpty()) {
            rule.onAllNodesWithText(option)[0].performClick()
            QA2.sleep(1_400)
        }
        rule.waitForIdle()
    }

    @Test
    fun darkTheme() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }
        QA2.step("open-appearance") {
            QA2.tapNav(rule, "More"); rule.onNodeWithTag("more-settings").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("settings-hub-appearance"), 15_000)
            rule.onNode(hasScrollAction())
                .performScrollToNode(hasTestTag("settings-hub-appearance"))
            rule.onNodeWithTag("settings-hub-appearance").performClick()
            QA2.sleep(1_300)
            QA2.save(rule, "36-appearance")
        }
        QA2.step("set-dark") {
            pickTheme("Dark")
            QA2.save(rule, "36d-appearance-dark")
        }
        QA2.step("dark-surfaces") {
            inAppBack()
            QA2.sleep(700)
            QA2.save(rule, "06-hub-dark")
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(12_000)
            QA2.sleep(2_500)
            QA2.save(rule, "07-home-dark")
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("ETH"))
            rule.onAllNodesWithText("ETH")[0].performClick()
            QA2.sleep(4_000)
            rule.waitForIdle()
            QA2.save(rule, "52-token-detail-dark")
            inAppBack()
        }
        QA2.step("restore-light") {
            QA2.tapNav(rule, "More"); rule.onNodeWithTag("more-settings").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("settings-hub-appearance"), 15_000)
            rule.onNode(hasScrollAction())
                .performScrollToNode(hasTestTag("settings-hub-appearance"))
            rule.onNodeWithTag("settings-hub-appearance").performClick()
            QA2.sleep(1_300)
            pickTheme("Light")
            inAppBack()
        }
        QA2.flushLog("Z-theme")
    }
}
