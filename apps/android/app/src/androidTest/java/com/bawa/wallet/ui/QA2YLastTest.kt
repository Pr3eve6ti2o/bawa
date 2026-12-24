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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** QA2-Y final fix-up: theme picker (dropdown), Contacts /
 *  Advanced-About, Collectibles + NFT detail, Scan attempt. */
@OptIn(ExperimentalTestApi::class)
class QA2YLastTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2YLastTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun inAppBack() {
        // Icon back (CD "Back") in current top bars.
        val n = rule.onAllNodes(hasContentDescription("Back"))
            .fetchSemanticsNodes()
        if (n.isNotEmpty()) {
            rule.onAllNodes(hasContentDescription("Back"))[0].performClick()
            QA2.sleep(900)
        } else {
            QA2.note("no in-app back node")
        }
    }

    private fun hubOpen(tag: String, saveName: String) {
        // Dispatches on the tag's current IA home.
        QA2.openRow(rule, tag)
        QA2.save(rule, saveName)
    }

    private fun setTheme(option: String) {
        // PickerField: tap the field showing the current value, then
        // the option in the dropdown menu (second root).
        val cur = rule.onAllNodesWithText("System").fetchSemanticsNodes()
            .ifEmpty { rule.onAllNodesWithText("Light").fetchSemanticsNodes() }
            .ifEmpty { rule.onAllNodesWithText("Dark").fetchSemanticsNodes() }
        QA2.note("theme current nodes=${cur.size}")
        if (cur.isNotEmpty()) {
            rule.onAllNodesWithText(
                when {
                    rule.onAllNodesWithText("System").fetchSemanticsNodes().isNotEmpty() -> "System"
                    rule.onAllNodesWithText("Light").fetchSemanticsNodes().isNotEmpty() -> "Light"
                    else -> "Dark"
                }
            )[0].performClick()
            QA2.sleep(1_000)
            QA2.save(rule, "36c-theme-picker-open")
            val opt = rule.onAllNodesWithText(option).fetchSemanticsNodes()
            QA2.note("theme option $option nodes=${opt.size}")
            if (opt.isNotEmpty()) {
                rule.onAllNodesWithText(option)[0].performClick()
                QA2.sleep(1_200)
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun lastSuite() {
        QA2.step("unlock") { QA2.unlockIfNeeded(rule) }

        QA2.step("dark-theme") {
            hubOpen("settings-hub-appearance", "36-appearance")
            setTheme("Dark")
            QA2.save(rule, "36d-appearance-dark-chosen")
            inAppBack()
            QA2.sleep(700)
            QA2.save(rule, "06-hub-dark")
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(12_000)
            QA2.sleep(2_500)
            QA2.save(rule, "07-home-dark")
            rule.onNode(hasScrollAction()).performScrollToNode(hasText("Ethereum"))
            rule.onAllNodesWithText("Ethereum")[0].performClick()
            QA2.sleep(4_000)
            rule.waitForIdle()
            QA2.save(rule, "52-token-detail-dark")
            inAppBack()
        }
        QA2.step("restore-light") {
            hubOpen("settings-hub-appearance", "36e-appearance-restore")
            setTheme("Light")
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
            inAppBack()
        }
        QA2.step("collectibles") {
            QA2.tapNav(rule, "Home")
            rule.waitForHomeTotal(12_000)
            QA2.sleep(2_000)
            val seg = rule.onAllNodesWithText("Collectibles").fetchSemanticsNodes()
            QA2.note("collectibles nodes=${seg.size}")
            if (seg.isNotEmpty()) {
                rule.onAllNodesWithText("Collectibles")[0].performClick()
                QA2.sleep(4_000)
                rule.waitForIdle()
                QA2.save(rule, "16-collectibles")
            }
        }
        QA2.step("nft-detail") {
            val tiles = rule.onAllNodesWithText("#", substring = true)
                .fetchSemanticsNodes()
            QA2.note("nft #-nodes=${tiles.size}")
            if (tiles.isNotEmpty()) {
                rule.onAllNodesWithText("#", substring = true)[0].performClick()
            } else {
                rule.onRoot().performTouchInput {
                    val p = Offset(center.x - 270f, center.y + 260f)
                    down(p)
                    up()
                }
            }
            QA2.sleep(2_500)
            rule.waitForIdle()
            QA2.save(rule, "18-nft-detail")
            inAppBack()
        }
        QA2.step("scan-attempt") {
            QA2.tapNav(rule, "Home")
            QA2.sleep(1_500)
            val scan = rule.onAllNodes(hasTestTag("hero-scan")).fetchSemanticsNodes()
            QA2.note("hero-scan nodes=${scan.size}")
            if (scan.isNotEmpty()) {
                rule.onNodeWithTag("hero-scan").performClick()
                QA2.sleep(2_500)
                QA2.save(rule, "55-scan")
            }
        }
        QA2.flushLog("Y-last")
    }
}
