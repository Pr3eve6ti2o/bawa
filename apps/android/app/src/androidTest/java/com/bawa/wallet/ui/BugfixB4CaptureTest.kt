package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test

/** BUGFIX B4 secondary-screen captures, real app, empty QA wallet. */
@OptIn(ExperimentalTestApi::class)
class BugfixB4CaptureTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val prefix: String
        get() = InstrumentationRegistry.getArguments().getString("b4prefix") ?: "b4"

    private fun back() {
        // In-app back first: system back exits from some
        // sub-screens instead of returning to the hub.
        val inApp = rule.onAllNodesWithText("←", substring = true)
        if (inApp.fetchSemanticsNodes().isNotEmpty()) {
            runCatching { inApp[0].performClick() }
        } else {
            rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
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
    private fun shot(name: String, settle: Long = 2_500) { qaSleep(settle); qaSave(rule, "$prefix-$name.png") }

    @Test fun captureSecondary() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        shot("welcome", 1_000)
        qaImport(rule)
        qaWaitForAnyText(rule, listOf("Assets"), 30_000)
        qaSleep(3_000)

        // Settings legs first (auto-lock is 1 minute).
        // Current IA: More -> Settings hub (five rows);
        // Accounts/Approvals live in More only.
        qaOpenSettingsHub(rule)
        shot("settings", 1_200)
        if (tapTag("settings-hub-security")) { shot("security", 1_500); back() }
        if (tapTag("settings-hub-networks")) { shot("networks", 2_000); back() }
        if (tapTag("settings-hub-advanced")) { shot("advanced", 1_500); back() }
        qaOpenMoreRow(rule, "more-accounts")
        shot("accounts", 1_500); back()
        qaOpenMoreRow(rule, "more-approvals")
        qaWaitForAnyText(rule, listOf("approvals", "Checking", "Couldn't"), 25_000)
        shot("approvals", 1_500); back()
        qaUnlockIfLocked(rule)
        tapBottomNav(rule, "Home")
        qaSleep(1_500)
        if (tapText("Collectibles")) { shot("collectibles", 5_000); tapText("Assets"); qaSleep(800) }
        qaUnlockIfLocked(rule)
        if (tapText("Search", substring = true)) { shot("search", 2_500); back() }
        if (tapTag("activity-open")) { shot("activity", 5_000); back() }
        qaUnlockIfLocked(rule)
        if (tapTag("positions-open")) {
            qaWaitForAnyText(rule, listOf("positions", "Couldn't check", "Your positions"), 25_000)
            shot("positions", 1_500); back()
        }
        if (tapTag("dapps-open")) { shot("dapps", 2_500); back() }
        qaUnlockIfLocked(rule)
        qaOpenMoreRow(rule, "more-receive")
        qaSleep(1_500)
        if (tapText("Bitcoin")) { shot("nonevm", 4_000); back() }
        qaUnlockIfLocked(rule)
        qaOpenSettingsHub(rule)
        qaSleep(800)
        if (tapText("Lock wallet now")) { shot("unlock", 1_500) }
    }
}
