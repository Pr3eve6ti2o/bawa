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

/**
 * BUGFIX B3 money-screen captures: real app, imported empty
 * wallet, one pass over Portfolio / Send / Swap / Receive /
 * Token. Prefix comes from the instrumentation arg `b3prefix`
 * (before/after, light/dark runs share this one drive).
 */
@OptIn(ExperimentalTestApi::class)
class BugfixB3CaptureTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val prefix: String
        get() = InstrumentationRegistry.getArguments().getString("b3prefix") ?: "b3"

    private fun passGate() {
        if (rule.onAllNodes(hasTestTag("scam-gate-checkbox"))
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
            qaSleep(800)
        }
    }

    @Test
    fun captureMoneyScreens() {
        qaImport(rule)
        qaWaitForAnyText(rule, listOf("Assets"), 30_000)
        qaSleep(4_000)
        qaSave(rule, "$prefix-portfolio.png")

        tapBottomNav(rule, "Send")
        qaSleep(800)
        passGate()
        qaSleep(1_500)
        qaSave(rule, "$prefix-send.png")

        tapBottomNav(rule, "Swap")
        qaSleep(800)
        passGate()
        qaSleep(1_500)
        qaSave(rule, "$prefix-swap.png")

        tapBottomNav(rule, "Receive")
        qaSleep(2_000)
        qaSave(rule, "$prefix-receive.png")
        // Open the Ethereum receive QR when the row is present.
        val eth = rule.onAllNodesWithText("Ethereum")
        if (eth.fetchSemanticsNodes().isNotEmpty()) {
            eth[0].performScrollTo()
            eth[0].performClick()
            qaSleep(2_000)
            qaSave(rule, "$prefix-receive-qr.png")
            rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            qaSleep(800)
        }

        tapBottomNav(rule, "Portfolio")
        qaSleep(1_500)
        // Zero rows may sit behind the collapsed divider.
        listOf("Zero balances", "Small balances", "Empty networks").forEach { label ->
            val nodes = rule.onAllNodesWithText(label, substring = true)
            if (nodes.fetchSemanticsNodes().isNotEmpty()) {
                runCatching { nodes[0].performScrollTo(); nodes[0].performClick() }
                qaSleep(800)
            }
        }
        val rows = rule.onAllNodesWithText("Abstract")
        if (rows.fetchSemanticsNodes().isNotEmpty()) {
            rows[0].performScrollTo()
            rows[0].performClick()
            qaSleep(3_000)
            qaSave(rule, "$prefix-token.png")
        }
    }
}
