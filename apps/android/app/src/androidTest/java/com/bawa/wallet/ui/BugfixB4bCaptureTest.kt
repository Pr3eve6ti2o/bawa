package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/** BUGFIX B4b captures, real app, empty QA wallet. */
@OptIn(ExperimentalTestApi::class)
class BugfixB4bCaptureTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        val inApp = rule.onAllNodesWithText("←", substring = true)
        if (inApp.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { inApp[0].performClick() }
        } else {
            rule.activityRule.scenario.onActivity {
                it.onBackPressedDispatcher.onBackPressed()
            }
        }
        qaSleep(900)
    }

    private fun tapText(text: String, substring: Boolean = false): Boolean {
        val n = rule.onAllNodesWithText(text, substring = substring)
        if (n.fetchSemanticsNodes().isEmpty()) return false
        runCatching { n[0].performScrollTo() }
        qaSleep(300)
        return runCatching { n[0].performClick(); true }.getOrDefault(false)
    }

    private fun tapTag(tag: String): Boolean {
        val n = rule.onAllNodes(hasTestTag(tag))
        if (n.fetchSemanticsNodes().isEmpty()) return false
        runCatching { n[0].performScrollTo() }
        qaSleep(300)
        return runCatching { n[0].performClick(); true }.getOrDefault(false)
    }

    private fun shot(name: String, settle: Long = 2_000) {
        qaSleep(settle)
        qaSave(rule, "b4b-$name.png")
    }

    @Test fun captureB4b() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        qaImport(rule)
        qaWaitForAnyText(rule, listOf("Assets"), 30_000)
        qaSleep(3_000)

        // Portfolio scrolled: sticky small-balances header (RSRCH-289).
        runCatching {
            rule.onNodeWithTag("ptr-portfolio").performTouchInput { swipeUp() }
        }
        shot("portfolio-scrolled", 1_500)
        runCatching {
            rule.onNodeWithTag("ptr-portfolio").performTouchInput {
                swipeUp(); swipeUp()
            }
        }
        shot("portfolio-sticky", 1_500)

        // Activity: RPC-log bounds labels (WB-16).
        if (tapTag("activity-open")) {
            qaSleep(6_000)
            shot("activity-bounds", 1_500)
            back()
        }
        qaUnlockIfLocked(rule)

        // Positions: blended APY / emergency exit surface (empty QA
        // wallet shows the verdict; sections render when held).
        if (tapTag("positions-open")) {
            qaWaitForAnyText(
                rule, listOf("positions", "Couldn't check", "Your positions"),
                25_000,
            )
            shot("positions", 1_500)
            back()
        }
        qaUnlockIfLocked(rule)

        // Security: daily cap + backup drill controls (WB-30/RSRCH-052).
        tapBottomNav(rule, "Settings")
        shot("settings", 1_200)
        if (tapTag("settings-hub-security")) {
            qaSleep(1_200)
            tapText("Daily sending cap", substring = true)
            shot("security-daily-cap", 1_200)
            tapText("Backup check reminder", substring = true)
            shot("security-backup-drill", 1_200)
            back()
        }
    }
}
