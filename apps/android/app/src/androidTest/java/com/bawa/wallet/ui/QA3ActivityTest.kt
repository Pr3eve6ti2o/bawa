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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA pass: Activity feed + tx detail + filters sheet, Positions, Collectibles (own wallet). */
@OptIn(ExperimentalTestApi::class)
class QA3ActivityTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA3ActivityTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun detailOpen(): Boolean =
        rule.onAllNodes(hasTestTag("activity-detail-spine")).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun activityPositionsCollectiblesJourney() {
        qaImport(rule)

        // Activity feed (footer row: scroll into composition first).
        qaRunCatching("QA3ActivityTest.kt:44") { qaScrollToTagAndTap(rule, "activity-open") }
        qaSleep(4_000)
        qaSave(rule, "qa-22-activity-feed.png")

        // Transaction detail: tap a feed row by position;
        // capture only if the detail actually opened.
        qaRunCatching("QA3ActivityTest.kt:50") {
            rule.onRoot().performTouchInput { click(Offset(center.x, center.y * 0.55f)) }
            qaSleep(2_500)
            if (detailOpen()) {
                qaSave(rule, "qa-24-tx-detail.png")
                qaBack()
            }
        }

        // Filters sheet.
        qaRunCatching("QA3ActivityTest.kt:60") {
            rule.onNodeWithTag("activity-filters").performClick()
            qaSleep(1_200)
            qaSave(rule, "qa-23-activity-filters-sheet.png")
            qaBack()
        }
        qaGoHome(rule)

        // Positions (footer row, same treatment).
        qaRunCatching("QA3ActivityTest.kt:69") { qaScrollToTagAndTap(rule, "positions-open") }
        qaSleep(4_000)
        qaSave(rule, "qa-25-positions.png")
        qaGoHome(rule)

        // Collectibles segment (own wallet). The segment
        // option carries the click action; the bare text
        // node does not (run 3's tap silently missed).
        qaRunCatching("QA3ActivityTest.kt:77") {
            rule.onNode(hasText("Collectibles") and hasClickAction()).performClick()
        }
        qaSleep(4_000)
        qaSave(rule, "qa-26-collectibles-own.png")
    }
}
