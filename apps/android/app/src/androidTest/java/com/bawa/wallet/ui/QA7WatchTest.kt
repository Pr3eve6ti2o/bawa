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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA pass: watch-only session (vitalik.eth's address) —
 * watch home, populated Collectibles grid, NFT detail,
 * watch activity feed.
 */
@OptIn(ExperimentalTestApi::class)
class QA7WatchTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA7WatchTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun watchJourney() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithTag("welcome-watch").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("watch-address"), 15_000)
        rule.onNodeWithTag("watch-address").performTextInput(QA_VITALIK)
        rule.onNodeWithTag("watch-name").performTextInput("Cold storage")
        rule.onNodeWithTag("watch-add").performScrollTo()
        rule.onNodeWithTag("watch-add").performClick()
        // The watch home may greet with the WATCH-ONLY
        // marker or the plain hero total; accept either.
        val admitted = qaWaitTextExists(rule, "WATCH-ONLY", 30_000) ||
            qaWaitHomeTotal(rule, 10_000)
        if (!admitted) {
            // Record what the watch form shows instead of dying.
            qaSave(rule, "qa-54-watch-add-state.png")
            throw AssertionError("watch session was not admitted")
        }
        qaSleep(4_000)
        qaSave(rule, "qa-54-watch-home.png")

        // Populated collectibles grid. The segment option
        // itself carries the click action; a bare text tap
        // silently missed in run 3 (qa-55 showed Assets).
        qaRunCatching("QA7WatchTest.kt:65") {
            rule.onNode(hasText("Collectibles") and hasClickAction()).performClick()
        }
        qaSleep(8_000)
        qaSave(rule, "qa-55-collectibles-watch.png")

        // NFT detail: tap the first tile by position
        // (tiles sit at ~80% height, below the search
        // field and filter chips — run 5's tap hit search).
        qaRunCatching("QA7WatchTest.kt:74") {
            rule.onRoot().performTouchInput {
                click(Offset(center.x * 0.5f, center.y * 1.6f))
            }
        }
        qaSleep(3_000)
        qaRunCatching("QA7WatchTest.kt:80") { qaSave(rule, "qa-56-nft-detail.png") }
        qaBack()

        // Back to Assets, then the watch activity feed.
        qaRunCatching("QA7WatchTest.kt:84") {
            rule.onNodeWithText("Assets").performClick()
            qaSleep(1_000)
            qaScrollToTagAndTap(rule, "activity-open")
            qaSleep(4_000)
            qaSave(rule, "qa-57-watch-activity.png")
        }
    }
}
