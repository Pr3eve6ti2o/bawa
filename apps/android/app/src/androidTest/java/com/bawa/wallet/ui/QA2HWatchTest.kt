package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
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
class QA2HWatchTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2HWatchTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun watchFlow() {
        QA2.step("watch-form") {
            rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
            rule.onNodeWithTag("welcome-watch").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "23a-watch-form")
        }
        QA2.step("watch-add") {
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            QA2.note("watch fields=${fields.size}")
            if (fields.isNotEmpty()) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput(QA2.VITALIK)
            }
            QA2.sleep(800)
            QA2.save(rule, "23b-watch-filled")
            for (label in listOf("Watch", "Add", "Continue", "Save")) {
                val n = rule.onAllNodesWithText(label, substring = true).fetchSemanticsNodes()
                if (n.isNotEmpty()) {
                    rule.onAllNodesWithText(label, substring = true)[0].performClick()
                    QA2.note("watch confirm tapped: $label")
                    break
                }
            }
            QA2.sleep(3_000)
            rule.waitForIdle()
            QA2.save(rule, "23c-watch-home")
        }
        QA2.step("watch-activity") {
            val open = rule.onAllNodes(hasTestTagSafe("activity-open")).fetchSemanticsNodes()
            QA2.note("watch activity-open nodes=${open.size}")
            if (open.isNotEmpty()) {
                rule.onNodeWithTag("activity-open").performClick()
                QA2.sleep(6_000)
                rule.waitForIdle()
                QA2.save(rule, "19-watch-activity")
            }
        }
        QA2.flushLog("H-watch")
    }

    private fun hasTestTagSafe(tag: String) = androidx.compose.ui.test.hasTestTag(tag)
}
