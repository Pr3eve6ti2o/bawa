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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-X3 fix-up: Appearance/dark, remaining Settings rows, Accounts,
 *  SOL detail/send/stake, Discover + Search, and (last) the BTC-detail
 *  system-Back probe. */
@OptIn(ExperimentalTestApi::class)
class QA2X3SettingsNonEvmTest {

    @After
    fun assertNoSwallowedFailures() {
        qaAssertNoNavFailures("QA2X3SettingsNonEvmTest")
    }

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2X3SettingsNonEvmTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(700)
    }

    private fun inAppBack() {
        // Icon back (CD "Back") in current top bars.
        val n = rule.onAllNodes(hasContentDescription("Back"))
            .fetchSemanticsNodes()
        if (n.isNotEmpty()) {
            rule.onAllNodes(hasContentDescription("Back"))[0].performClick()
            QA2.sleep(800)
        } else {
            QA2.note("no in-app back node")
        }
    }

    private fun hubOpen(tag: String, saveName: String) {
        // Dispatches on the tag's current IA home.
        QA2.openRow(rule, tag)
        QA2.save(rule, saveName)
    }

    private fun swipeScroll(times: Int) {
        repeat(times) {
            rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            QA2.sleep(450)
        }
        rule.waitForIdle()
    }

    @Test
    fun settingsAndNonEvm() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }

        // ---------- Appearance + dark ----------
        QA2.step("appearance") {
            hubOpen("settings-hub-appearance", "36-appearance")
        }
        QA2.step("hub-dark-and-token-dark") {
            val dark = rule.onAllNodesWithText("Dark").fetchSemanticsNodes()
            QA2.note("dark nodes=${dark.size}")
            if (dark.isNotEmpty()) {
                rule.onAllNodesWithText("Dark")[0].performClick()
                QA2.sleep(900)
            }
            inAppBack()
            QA2.sleep(600)
            QA2.save(rule, "06-hub-dark")
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(12_000)
            QA2.save(rule, "07-home-dark")
            val eth = rule.onAllNodesWithText("Ethereum").fetchSemanticsNodes()
            if (eth.isNotEmpty()) {
                rule.onAllNodesWithText("Ethereum")[0].performClick()
                QA2.sleep(3_500)
                rule.waitForIdle()
                QA2.save(rule, "52-token-detail-dark")
                inAppBack()
            }
            // Restore light.
            hubOpen("settings-hub-appearance", "36b-appearance-again")
            val light = rule.onAllNodesWithText("Light").fetchSemanticsNodes()
            if (light.isNotEmpty()) {
                rule.onAllNodesWithText("Light")[0].performClick()
                QA2.sleep(700)
            }
            inAppBack()
        }

        // ---------- Remaining hub rows ----------
        QA2.step("networks") {
            hubOpen("settings-hub-networks", "37-networks")
            swipeScroll(1)
            QA2.save(rule, "37b-networks-scrolled")
            inAppBack()
        }
        QA2.step("contacts") {
            hubOpen("more-contacts", "38-contacts")
            inAppBack()
        }
        QA2.step("advanced-about") {
            hubOpen("settings-hub-advanced", "40-advanced-top")
            inAppBack()
            // Version row is About's about-app (More > About).
            QA2.openRow(rule, "more-about")
            rule.onNode(hasScrollAction())
                .performScrollToNode(hasTestTag("about-app"))
            QA2.sleep(600)
            QA2.save(rule, "40b-advanced-about")
            val v = rule.onAllNodes(hasTestTag("about-app")).fetchSemanticsNodes()
            QA2.note("about-app nodes=${v.size}")
            inAppBack()
        }
        QA2.step("accounts") {
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(12_000)
            rule.onNodeWithTag("account-chip").performClick()
            QA2.sleep(1_300)
            rule.waitForIdle()
            QA2.save(rule, "31-accounts")
            val rows = rule.onAllNodesWithText("Account 2", substring = true)
                .fetchSemanticsNodes()
            QA2.note("account2 rows=${rows.size}")
            if (rows.isNotEmpty()) {
                rule.onAllNodesWithText("Account 2", substring = true)[0].performClick()
                QA2.sleep(2_500)
                rule.waitForIdle()
                QA2.save(rule, "32-accounts-switched")
                val back1 = rule.onAllNodesWithText("Account 1", substring = true)
                    .fetchSemanticsNodes()
                if (back1.isNotEmpty()) {
                    rule.onAllNodesWithText("Account 1", substring = true)[0].performClick()
                    QA2.sleep(2_000)
                }
            }
            inAppBack()
        }

        // ---------- SOL ----------
        QA2.step("sol-detail") {
            QA2.openRow(rule, "more-receive")
            QA2.sleep(1_300)
            val sol = rule.onAllNodesWithText("Solana").fetchSemanticsNodes()
            QA2.note("sol rows=${sol.size}")
            if (sol.isNotEmpty()) {
                rule.onAllNodesWithText("Solana")[0].performClick()
                QA2.sleep(2_000)
                rule.waitForIdle()
                QA2.save(rule, "53-sol-detail-top")
            }
        }
        QA2.step("sol-send") {
            val send = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
            QA2.note("sol send nodes=${send.size}")
            if (send.isNotEmpty()) {
                rule.onAllNodesWithText("Send")[0].performClick()
                QA2.sleep(1_200)
                // A first-send gate may intervene; dismiss by tag if so.
                if (rule.onAllNodes(hasTestTag("scam-gate-checkbox"))
                        .fetchSemanticsNodes().isNotEmpty()
                ) {
                    QA2.save(rule, "53a-sol-send-gate")
                    rule.onNodeWithTag("scam-gate-checkbox").performClick()
                    rule.onNodeWithTag("scam-gate-confirm").performClick()
                    QA2.sleep(1_200)
                }
                rule.waitForIdle()
                QA2.save(rule, "53b-sol-send-form")
                inAppBack()
            }
        }
        QA2.step("sol-stake") {
            swipeScroll(3)
            QA2.save(rule, "53c-sol-stake")
            inAppBack()
        }

        // ---------- Discover + Search ----------
        QA2.step("discover") {
            hubOpen("nav-browser", "30-discover")
        }
        QA2.step("dapp-sheet") {
            var opened = false
            for (n in listOf("Uniswap", "Aave", "Lido", "OpenSea", "Pancake")) {
                if (rule.onAllNodesWithText(n, substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                ) {
                    rule.onAllNodesWithText(n, substring = true)[0].performClick()
                    opened = true
                    break
                }
            }
            QA2.note("dapp tapped=$opened")
            QA2.sleep(1_200)
            rule.waitForIdle()
            QA2.save(rule, "30b-dapp-sheet")
            inAppBack()
            inAppBack()
        }
        QA2.step("search") {
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(12_000)
            rule.onNodeWithTag("global-search-entry").performClick()
            QA2.sleep(3_000)
            rule.waitForIdle()
            QA2.save(rule, "54-search-trending")
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            if (fields.isNotEmpty()) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput("USDC")
                QA2.sleep(2_500)
                rule.waitForIdle()
                QA2.save(rule, "54b-search-usdc")
            }
            inAppBack()
        }

        // ---------- BTC detail system-Back probe (LAST: may exit the app) ----------
        QA2.step("btc-back-probe") {
            QA2.openRow(rule, "more-receive")
            QA2.sleep(1_300)
            val btc = rule.onAllNodesWithText("Bitcoin").fetchSemanticsNodes()
            QA2.note("btc rows=${btc.size}")
            if (btc.isNotEmpty()) {
                rule.onAllNodesWithText("Bitcoin")[0].performClick()
                QA2.sleep(2_000)
                QA2.save(rule, "20-btc-detail-top")
                back()
                QA2.sleep(1_200)
                val alive = runCatching {
                    rule.onAllNodesWithText("Bitcoin").fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
                val onList = runCatching {
                    rule.onAllNodesWithText("Ethereum").fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
                QA2.note("BTC-BACK-PROBE alive=$alive receiveListVisible=$onList")
                if (alive) {
                    QA2.save(rule, "20b-btc-after-back")
                }
            }
        }
        QA2.flushLog("X3-settings-nonevm")
    }
}
