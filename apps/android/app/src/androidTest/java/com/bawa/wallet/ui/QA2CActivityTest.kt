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

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-C: Activity feed + tx detail, Positions, Collectibles + NFT detail, Approvals. */
@OptIn(ExperimentalTestApi::class)
class QA2CActivityTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2CActivityTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(700)
    }

    @Test
    fun activityAndCollectibles() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }
        QA2.step("goto-portfolio-top") {
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(15_000)
            rule.waitForIdle()
        }
        QA2.step("activity-open-early") {
            rule.onNodeWithTag("activity-open").performScrollTo()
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
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(700)
            rule.waitForIdle()
            QA2.save(rule, "13c-activity-scrolled")
        }
        QA2.step("activity-filters") {
            rule.onRoot().performTouchInput {
                // scroll back up in two half swipes
                swipeDown()
            }
            val chips = rule.onAllNodesWithText("Filters").fetchSemanticsNodes()
            QA2.note("filters nodes=${chips.size}")
            if (chips.isNotEmpty()) {
                rule.onAllNodesWithText("Filters")[0].performClick()
                QA2.sleep(1_200)
                rule.waitForIdle()
                QA2.save(rule, "13d-activity-filters-sheet")
                back()
            }
        }
        QA2.step("tx-detail") {
            val rows = rule.onAllNodesWithText("Received", substring = true).fetchSemanticsNodes()
            QA2.note("received rows=${rows.size}")
            if (rows.isNotEmpty()) {
                rule.onAllNodesWithText("Received", substring = true)[0].performClick()
                QA2.sleep(1_500)
                rule.waitForIdle()
                QA2.save(rule, "14-tx-detail")
                rule.onRoot().performTouchInput { swipeUp() }
                QA2.sleep(600)
                QA2.save(rule, "14b-tx-detail-scrolled")
                back()
            }
        }
        QA2.step("positions") {
            back()
            QA2.sleep(800)
            // Home: scroll to the Positions section title.
            var found = false
            repeat(5) {
                if (rule.onAllNodesWithText("Positions").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    return@repeat
                }
                rule.onRoot().performTouchInput { swipeUp() }
                QA2.sleep(500)
            }
            QA2.note("positions title found=$found")
            rule.waitForIdle()
            QA2.save(rule, "15-positions")
        }
        QA2.step("collectibles") {
            // Back to top of Home, then the Collectibles segment.
            back()
            QA2.sleep(600)
            QA2.tapNav(rule, "Home")
            QA2.sleep(1_000)
            val seg = rule.onAllNodesWithText("Collectibles").fetchSemanticsNodes()
            QA2.note("collectibles nodes=${seg.size}")
            if (seg.isNotEmpty()) {
                rule.onAllNodesWithText("Collectibles")[0].performClick()
                QA2.sleep(3_000)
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
                back()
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
            back()
        }
        QA2.flushLog("C-activity")
    }
}
