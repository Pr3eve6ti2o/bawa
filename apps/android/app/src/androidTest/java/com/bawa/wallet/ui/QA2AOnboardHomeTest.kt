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
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-A: onboarding peek (create path), then import + Home + token page. */
@OptIn(ExperimentalTestApi::class)
class QA2AOnboardHomeTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2AOnboardHomeTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(600)
    }

    @Test
    fun createPathPeek() {
        QA2.step("welcome") {
            rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
            rule.waitForIdle()
            QA2.save(rule, "01-welcome")
        }
        QA2.step("create-intro") {
            rule.onNodeWithText("Create new wallet").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("backup-intro"), 10_000)
            rule.waitForIdle()
            QA2.save(rule, "02-create-backup-intro")
        }
        QA2.step("backup-phrase") {
            rule.onNodeWithTag("backup-intro-continue").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("backup-reveal"), 10_000)
            QA2.save(rule, "03-backup-concealed")
            rule.onNodeWithTag("backup-reveal").performClick()
            rule.waitForIdle()
            QA2.save(rule, "03b-backup-revealed")
        }
        QA2.flushLog("A0-create")
    }

    @Test
    fun importHomeToken() {
        QA2.step("import") {
            QA2.importWallet(rule)
            QA2.save(rule, "04-home-first-paint")
        }
        QA2.step("home-settled") {
            QA2.sleep(9_000)
            rule.waitForIdle()
            QA2.save(rule, "04b-home-settled")
        }
        QA2.step("home-scroll") {
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(700)
            rule.waitForIdle()
            QA2.save(rule, "04c-home-scrolled")
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(700)
            rule.waitForIdle()
            QA2.save(rule, "04d-home-scrolled2")
        }
        QA2.step("open-eth-token") {
            // Scroll back to top first.
            rule.onRoot().performTouchInput { swipeUp() }
            val nodes = rule.onAllNodesWithText("Ethereum").fetchSemanticsNodes()
            QA2.note("ethereum nodes=${nodes.size}")
            rule.onAllNodesWithText("Ethereum")[0].performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("chart-plot"), 20_000)
            rule.waitForIdle()
            QA2.save(rule, "09-token-detail-top")
        }
        QA2.step("token-chart-wait") {
            QA2.sleep(6_000)
            rule.waitForIdle()
            QA2.save(rule, "09b-token-chart-loaded")
        }
        QA2.step("token-range-7d") {
            rule.onNodeWithText("7D").performClick()
            QA2.sleep(2_500)
            rule.waitForIdle()
            QA2.save(rule, "09c-token-range-7d")
        }
        QA2.step("token-chart-scrub") {
            rule.onNodeWithTag("chart-plot").performTouchInput {
                swipeLeft()
            }
            rule.waitForIdle()
            QA2.save(rule, "09d-token-chart-scrub")
        }
        QA2.step("token-scroll") {
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(700)
            rule.waitForIdle()
            QA2.save(rule, "10-token-scrolled")
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(700)
            rule.waitForIdle()
            QA2.save(rule, "10b-token-scrolled2")
        }
        QA2.step("token-dark") {
            back()
            QA2.sleep(800)
            QA2.tapNav(rule, "Settings")
            rule.waitUntilExactlyOneExists(hasText("Appearance"), 10_000)
            rule.onNodeWithText("Appearance").performClick()
            rule.waitUntilExactlyOneExists(hasText("Dark"), 10_000)
            QA2.save(rule, "36-appearance-light")
            rule.onNodeWithText("Dark").performClick()
            QA2.sleep(800)
            QA2.tapNav(rule, "Portfolio")
            rule.waitForHomeTotal(10_000)
            rule.waitForIdle()
            QA2.save(rule, "07-home-dark")
            val nodes = rule.onAllNodesWithText("Ethereum").fetchSemanticsNodes()
            if (nodes.isNotEmpty()) {
                rule.onAllNodesWithText("Ethereum")[0].performClick()
                rule.waitUntilExactlyOneExists(hasTestTag("chart-plot"), 15_000)
                QA2.sleep(3_000)
                rule.waitForIdle()
                QA2.save(rule, "52-token-detail-dark")
            }
        }
        QA2.step("restore-light") {
            back()
            QA2.sleep(600)
            QA2.tapNav(rule, "Settings")
            rule.waitUntilExactlyOneExists(hasText("Appearance"), 10_000)
            rule.onNodeWithText("Appearance").performClick()
            rule.waitUntilExactlyOneExists(hasText("Light"), 10_000)
            rule.onNodeWithText("Light").performClick()
            QA2.sleep(500)
        }
        QA2.flushLog("A-import-home-token")
    }
}
