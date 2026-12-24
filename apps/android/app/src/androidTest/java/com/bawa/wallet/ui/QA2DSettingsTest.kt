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
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-D: Settings hub + every sub-screen, Accounts, About. */
@OptIn(ExperimentalTestApi::class)
class QA2DSettingsTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2DSettingsTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(700)
    }

    private fun hub() {
        QA2.openSettingsHub(rule)
    }

    private fun openRow(text: String, substring: Boolean = false) {
        rule.onNodeWithText(text, substring = substring).performScrollTo()
        rule.onNodeWithText(text, substring = substring).performClick()
        QA2.sleep(1_200)
        rule.waitForIdle()
    }

    @Test
    fun settingsTour() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }
        QA2.step("hub-light") {
            hub()
            QA2.save(rule, "26-hub-light")
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(600)
            QA2.save(rule, "26b-hub-light-bottom")
        }
        QA2.step("security-defense") {
            rule.onNodeWithTag("settings-hub-security").performClick()
            rule.waitUntilExactlyOneExists(hasText("Defense System report"), 10_000)
            QA2.save(rule, "27-security-top")
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(600)
            QA2.save(rule, "27b-security-mid")
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(600)
            QA2.save(rule, "27c-security-lower")
        }
        QA2.step("security-device-stepup") {
            // Keep scrolling within Security for device trust + step-up + widget.
            repeat(3) {
                rule.onRoot().performTouchInput { swipeUp() }
                QA2.sleep(500)
            }
            QA2.save(rule, "28-security-device")
            repeat(3) {
                rule.onRoot().performTouchInput { swipeUp() }
                QA2.sleep(500)
            }
            QA2.save(rule, "28b-security-stepup-widget")
        }




        QA2.step("appearance") {
            back()
            QA2.sleep(600)
            openRow("Appearance")
            QA2.save(rule, "36-appearance")
        }
        QA2.step("hub-dark") {
            rule.onNodeWithText("Dark").performClick()
            QA2.sleep(800)
            back()
            QA2.sleep(600)
            QA2.save(rule, "06-hub-dark")
            openRow("Appearance")
            rule.onNodeWithText("Light").performClick()
            QA2.sleep(600)
            back()
        }
        QA2.step("networks") {
            QA2.sleep(600)
            openRow("Networks")
            QA2.save(rule, "37-networks")
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(500)
            QA2.save(rule, "37b-networks-scrolled")
            back()
        }
        QA2.step("contacts") {
            // Contacts live in More only (current IA).
            QA2.openRow(rule, "more-contacts")
            QA2.save(rule, "38-contacts")
            back()
        }
        QA2.step("advanced-about") {
            QA2.sleep(500)
            hub()
            openRow("Advanced")
            QA2.save(rule, "40-advanced-top")
            back()
            // Version lives on About (More > About) now,
            // tagged about-app; Advanced carries developer
            // details only, no version row.
            QA2.openRow(rule, "more-about")
            QA2.save(rule, "40b-advanced-about")
            val tag = rule.onAllNodes(hasTestTag("about-app")).fetchSemanticsNodes()
            QA2.note("about-app tag nodes=${tag.size}")
            back()
        }
        QA2.step("accounts") {
            QA2.sleep(500)
            // Accounts is reached from the Home account chip.
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(10_000)
            rule.onNodeWithTag("account-chip").performClick()
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "31-accounts")
        }
        QA2.step("accounts-switch") {
            val rows = rule.onAllNodesWithText("Account 2", substring = true)
                .fetchSemanticsNodes()
            QA2.note("account2 rows=${rows.size}")
            if (rows.isNotEmpty()) {
                rule.onAllNodesWithText("Account 2", substring = true)[0].performClick()
                QA2.sleep(2_500)
                rule.waitForIdle()
                QA2.save(rule, "32-accounts-switched")
                // Switch back to Account 1.
                val back1 = rule.onAllNodesWithText("Account 1", substring = true)
                    .fetchSemanticsNodes()
                if (back1.isNotEmpty()) {
                    rule.onAllNodesWithText("Account 1", substring = true)[0].performClick()
                    QA2.sleep(2_000)
                }
            }
            back()
        }
        QA2.flushLog("D-settings")
    }
}
