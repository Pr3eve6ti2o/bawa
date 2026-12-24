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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-X2 fix-up: Activity feed (via scroll-to-node), tx detail, filters, Positions, Collectibles. */
@OptIn(ExperimentalTestApi::class)
class QA2X2ActivityTest {

    @After
    fun assertNoSwallowedFailures() {
        qaAssertNoNavFailures("QA2X2ActivityTest")
    }

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2X2ActivityTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun scrollableSwipe(times: Int) {
        repeat(times) {
            rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            QA2.sleep(450)
        }
        rule.waitForIdle()
    }

    @Test
    fun activitySuite() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }
        QA2.step("open-activity") {
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(15_000)
            QA2.sleep(2_000)
            rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("activity-open"))
            QA2.sleep(600)
            rule.onNodeWithTag("activity-open").performClick()
            QA2.sleep(1_200)
            QA2.save(rule, "13a-activity-early")
        }
        QA2.step("activity-settled") {
            QA2.sleep(12_000)
            rule.waitForIdle()
            QA2.save(rule, "13b-activity-settled")
        }
        QA2.step("activity-scroll") {
            scrollableSwipe(2)
            QA2.save(rule, "13c-activity-scrolled")
        }
        QA2.step("activity-filters") {
            // Scroll back to the top of the feed first.
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("Activity"))
            QA2.sleep(600)
            var opened = false
            qaRunCatching("QA2X2ActivityTest.kt:69") {
                rule.onNode(hasContentDescription("Filters")).performClick()
                opened = true
            }
            if (!opened) {
                val chips = rule.onAllNodesWithText("Filters").fetchSemanticsNodes()
                QA2.note("filters text nodes=${chips.size}")
                if (chips.isNotEmpty()) {
                    rule.onAllNodesWithText("Filters")[0].performClick()
                    opened = true
                }
            }
            QA2.note("filters opened=$opened")
            if (opened) {
                QA2.sleep(1_200)
                rule.waitForIdle()
                QA2.save(rule, "13d-activity-filters-sheet")
            }
        }
        QA2.step("tx-detail") {
            if (rule.onAllNodesWithText("Filters").fetchSemanticsNodes().isNotEmpty()) {
                // Sheet may be open; close by tapping a row area is risky —
                // use the sheet's own close affordance if present.
                qaRunCatching("QA2X2ActivityTest.kt:92") { rule.onNodeWithTag("activity-notices").performClick() }
            }
            val rows = rule.onAllNodesWithText("Received", substring = true)
                .fetchSemanticsNodes()
            QA2.note("received rows=${rows.size}")
            if (rows.isNotEmpty()) {
                rule.onAllNodesWithText("Received", substring = true)[0].performClick()
                QA2.sleep(1_800)
                rule.waitForIdle()
                QA2.save(rule, "14-tx-detail")
                scrollableSwipe(1)
                QA2.save(rule, "14b-tx-detail-scrolled")
            }
        }
        QA2.step("positions") {
            QA2.tapNav(rule, "Home")
            QA2.sleep(1_500)
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("Positions"))
            QA2.sleep(700)
            rule.waitForIdle()
            QA2.save(rule, "15-positions")
        }
        QA2.step("collectibles") {
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("Collectibles"))
            QA2.sleep(600)
            val seg = rule.onAllNodesWithText("Collectibles").fetchSemanticsNodes()
            QA2.note("collectibles nodes=${seg.size}")
            if (seg.isNotEmpty()) {
                rule.onAllNodesWithText("Collectibles")[0].performClick()
                QA2.sleep(3_500)
                rule.waitForIdle()
                QA2.save(rule, "16-collectibles")
            }
        }
        QA2.step("nft-detail") {
            val tiles = rule.onAllNodesWithText("#", substring = true).fetchSemanticsNodes()
            QA2.note("nft #-nodes=${tiles.size}")
            if (tiles.isNotEmpty()) {
                rule.onAllNodesWithText("#", substring = true)[0].performClick()
                QA2.sleep(2_000)
                rule.waitForIdle()
                QA2.save(rule, "18-nft-detail")
            }
        }
        QA2.step("approvals") {
            // Approvals live in More only (current IA).
            QA2.openRow(rule, "more-approvals")
            QA2.sleep(1_500)
            QA2.save(rule, "42-approvals-early")
            QA2.sleep(8_000)
            rule.waitForIdle()
            QA2.save(rule, "42b-approvals-settled")
        }
        QA2.flushLog("X2-activity")
    }
}
