package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-G: Unlock screen (after auto-lock) — run against an existing vault. */

// F5 (DL-209): split from QA2GUnlockWatchTest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

@OptIn(ExperimentalTestApi::class)
class QA2GUnlockTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2GUnlockTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun unlockScreen() {
        QA2.step("settle-home") {
            // If already locked, capture immediately.
            val locked = rule.onAllNodesWithText("Unlock with fingerprint")
                .fetchSemanticsNodes().isNotEmpty()
            if (!locked) {
                QA2.unlockIfNeeded(rule)
                rule.waitForHomeTotal(15_000)
                // Idle past the 2-minute auto-lock.
                QA2.sleep(135_000)
            }
            rule.waitForIdle()
            QA2.save(rule, "05-unlock")
        }
        QA2.step("unlock-again") {
            QA2.unlockIfNeeded(rule)
            QA2.save(rule, "05b-after-unlock")
        }
        QA2.flushLog("G-unlock")
    }
}
