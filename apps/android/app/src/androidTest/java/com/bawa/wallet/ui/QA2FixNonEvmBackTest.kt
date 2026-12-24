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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA2-002 regression: system Back from the BTC and SOL detail
 * pages (opened from the Receive list) must pop back to the
 * Receive list — never finish the activity. The QA2 probe
 * that reported the bug tapped a below-the-fold row without
 * scrolling and never verified the detail had opened, so
 * this test scrolls the row into view and asserts the detail
 * is on screen BEFORE the Back press; it cannot pass
 * vacuously from the list.
 */
@OptIn(ExperimentalTestApi::class)
class QA2FixNonEvmBackTest {

    @After
    fun assertNoSwallowedFailures() {
        qaAssertNoNavFailures("QA2FixNonEvmBackTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun systemBack() {
        InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        qaSleep(1_000)
        rule.waitForIdle()
    }

    private fun openDetailAndBackOut(rowTag: String, family: String) {
        // Scroll the row into the viewport first (the list is a
        // scrolling column; an off-screen semantics click lands
        // nowhere), then tap it by its stable tag.
        rule.onAllNodes(hasScrollAction())[0]
            .performScrollToNode(hasTestTag(rowTag))
        qaSleep(600)
        rule.onNodeWithTag(rowTag).performClick()
        qaSleep(2_000)
        rule.waitForIdle()
        // The detail must actually be open: its own back
        // affordance ("← Portfolio") is the marker. Without
        // this assertion the Back press below proves nothing.
        assertTrue(
            "$family detail did not open",
            rule.onAllNodesWithText("← Portfolio")
                .fetchSemanticsNodes().isNotEmpty(),
        )
        qaSave(rule, "qa2fix-$family-detail.png")
        systemBack()
        // Back on the list, activity alive: the list's search
        // field is composed again.
        assertTrue(
            "system Back from the $family detail did not return to the Receive list",
            runCatching {
                rule.onAllNodes(hasTestTag("receive-search"))
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false),
        )
        qaSave(rule, "qa2fix-$family-back-to-list.png")
    }

    @Test
    fun backFromBtcAndSolDetailsReturnsToReceiveList() {
        qaImport(rule)
        qaUnlockIfLocked(rule)
        qaTapNav(rule, "Receive")
        rule.waitUntilExactlyOneExists(hasTestTag("receive-search"), 15_000)
        openDetailAndBackOut("receive-asset-nonevm-btc", "btc")
        openDetailAndBackOut("receive-asset-nonevm-sol", "sol")
    }
}
