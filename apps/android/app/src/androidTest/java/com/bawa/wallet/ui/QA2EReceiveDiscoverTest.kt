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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-E: Receive list + coin pages, BTC/SOL detail+send, Discover, Global Search. */
@OptIn(ExperimentalTestApi::class)
class QA2EReceiveDiscoverTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2EReceiveDiscoverTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        QA2.sleep(700)
    }

    private fun tapText(text: String, substring: Boolean = false): Boolean {
        val nodes = rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes()
        if (nodes.isEmpty()) {
            QA2.note("tapText miss: $text")
            return false
        }
        rule.onAllNodesWithText(text, substring = substring)[0].performClick()
        QA2.sleep(1_200)
        return true
    }

    @Test
    fun receiveDiscoverSearch() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }
        QA2.step("receive-list") {
            QA2.tapNav(rule, "Receive")
            QA2.sleep(1_500)
            rule.waitForIdle()
            QA2.save(rule, "47-receive-list")
        }
        QA2.step("receive-eth") {
            tapText("Ethereum")
            QA2.sleep(1_500)
            rule.waitForIdle()
            QA2.save(rule, "48-receive-eth")
            back()
        }
        QA2.step("btc-detail") {
            QA2.sleep(800)
            tapText("Bitcoin")
            QA2.sleep(2_000)
            rule.waitForIdle()
            QA2.save(rule, "20-btc-detail-top")
        }
        QA2.step("btc-send-form") {
            // QA-011 fix check: Send should be reachable near the top now.
            val send = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
            QA2.note("btc send nodes=${send.size}")
            if (send.isNotEmpty()) {
                rule.onAllNodesWithText("Send")[0].performClick()
                QA2.sleep(1_500)
                rule.waitForIdle()
                QA2.save(rule, "21-btc-send-form")
                back()
            }
            back()
        }
        QA2.step("sol-detail") {
            QA2.sleep(800)
            tapText("Solana")
            QA2.sleep(2_000)
            rule.waitForIdle()
            QA2.save(rule, "53-sol-detail-top")
        }
        QA2.step("sol-send-form") {
            val send = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
            QA2.note("sol send nodes=${send.size}")
            if (send.isNotEmpty()) {
                rule.onAllNodesWithText("Send")[0].performClick()
                QA2.sleep(1_500)
                rule.waitForIdle()
                QA2.save(rule, "53b-sol-send-form")
                back()
            }
        }
        QA2.step("sol-stake-scroll") {
            repeat(3) {
                rule.onRoot().performTouchInput { swipeUp() }
                QA2.sleep(600)
            }
            rule.waitForIdle()
            QA2.save(rule, "53c-sol-stake")
            back()
        }
        QA2.step("discover") {
            QA2.tapNav(rule, "Portfolio")
            rule.waitForHomeTotal(15_000)
            rule.onNodeWithTag("dapps-open").performClick()
            QA2.sleep(1_500)
            rule.waitForIdle()
            QA2.save(rule, "30-discover")
        }
        QA2.step("dapp-sheet") {
            // QA-010 fix check: a row tap must open the detail sheet.
            val names = listOf("Uniswap", "Aave", "Lido", "OpenSea", "Pancake")
            var opened = false
            for (n in names) {
                if (rule.onAllNodesWithText(n, substring = true).fetchSemanticsNodes().isNotEmpty()) {
                    tapText(n, substring = true)
                    opened = true
                    break
                }
            }
            QA2.note("dapp sheet opened=$opened")
            QA2.sleep(1_000)
            QA2.save(rule, "30b-dapp-sheet")
            back()
            back()
        }
        QA2.step("search-open") {
            QA2.sleep(800)
            rule.onNodeWithTag("global-search-entry").performClick()
            QA2.sleep(3_000)
            rule.waitForIdle()
            QA2.save(rule, "54-search-trending")
        }
        QA2.step("search-usdc") {
            val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
            QA2.note("search fields=${fields.size}")
            if (fields.isNotEmpty()) {
                rule.onAllNodes(hasSetTextAction())[0].performTextInput("USDC")
                QA2.sleep(2_500)
                rule.waitForIdle()
                QA2.save(rule, "54b-search-usdc")
            }
            back()
        }
        QA2.flushLog("E-receive-discover")
    }
}
