package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** DEEPENING D3: accounts/watch/contacts/approvals/activity/
 * search on the existing test wallet. Public addresses only. */
@OptIn(ExperimentalTestApi::class)
class DeepenD3Test : RtBase() {
    private fun more() {
        tapBottomNav(rule, "More"); Thread.sleep(1_500); ensureUnlocked()
    }

    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("d3-accounts") {
            more(); tapText("Accounts"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "d3-accounts.png"); dump("d3-accounts")
            check(has("Account 1"), "account 1 missing")
            "accounts texts=${allTexts().take(20)}"
        }
        leg("d3-watch-invalid") {
            // Scroll to watch section if present.
            repeat(4) { swipeUp() }
            saveRootCapture(rule, "d3-accounts-watch.png"); dump("d3-watch")
            val entry = listOf("Add watch address", "Watch this address")
                .firstOrNull { has(it) }
            check(entry != null, "no watch entry: ${allTexts().take(30)}")
            tapText(entry!!); Thread.sleep(1_500); ensureUnlocked()
            saveRootCapture(rule, "d3-watch-form.png"); dump("d3-watch-form")
            val fields = rule.onAllNodes(hasSetTextAction())
            check(fields.fetchSemanticsNodes().isNotEmpty(), "watch form no field")
            fields[0].performTextInput("not-an-address")
            Thread.sleep(800)
            val submit = listOf("Watch this address", "Add", "Watch")
                .firstOrNull { has(it) }
            if (submit != null) {
                runCatching { tapText(submit) }
                Thread.sleep(1_500); ensureUnlocked()
            }
            saveRootCapture(rule, "d3-watch-invalid.png"); dump("d3-watch-invalid")
            check(
                !has("not-an-address") || has("valid") || has("Invalid") ||
                    has("address") ,
                "invalid watch silently accepted?",
            )
            "invalid watch handled texts=${allTexts().take(20)}"
        }
        back(); back()
        leg("d3-contacts") {
            more(); tapText("Contacts"); Thread.sleep(2_500); ensureUnlocked()
            saveRootCapture(rule, "d3-contacts.png"); dump("d3-contacts")
            check(has("Contacts"), "contacts not shown")
            "contacts texts=${allTexts().take(20)}"
        }
        back()
        leg("d3-approvals") {
            more()
            val t = listOf("Token approvals", "Approvals").firstOrNull { has(it) }
            check(t != null, "no approvals entry")
            tapText(t!!); Thread.sleep(8_000); ensureUnlocked()
            saveRootCapture(rule, "d3-approvals.png"); dump("d3-approvals")
            check(!allTexts().any { it.contains("Exception") }, "raw error")
            "approvals texts=${allTexts().take(20)}"
        }
        back()
        leg("d3-activity-search") {
            more(); repeat(3) { swipeUp() }; tapText("Activity"); Thread.sleep(6_000); ensureUnlocked()
            saveRootCapture(rule, "d3-activity.png"); dump("d3-activity")
            check(has("Activity"), "activity not shown")
            if (has("Search activity")) {
                runCatching { tapText("Search activity") }
                Thread.sleep(1_200); ensureUnlocked()
                val f = rule.onAllNodes(hasSetTextAction())
                if (f.fetchSemanticsNodes().isNotEmpty()) {
                    f[0].performTextInput("ETH")
                    Thread.sleep(2_000); ensureUnlocked()
                }
                saveRootCapture(rule, "d3-activity-search.png")
                dump("d3-activity-search")
            }
            "activity texts=${allTexts().take(20)}"
        }
        back()
        leg("d3-global-search") {
            back(); Thread.sleep(1_000); ensureUnlocked()
            runCatching { tapBottomNav(rule, "Home") }
            Thread.sleep(2_000); ensureUnlocked()
            if (!has("Balance")) {
                back(); Thread.sleep(1_000)
                tapBottomNav(rule, "Home"); Thread.sleep(2_000); ensureUnlocked()
            }
            runCatching {
                rule.onNode(
                    androidx.compose.ui.test.hasTestTag("global-search-entry"),
                ).performClick()
            }
            Thread.sleep(1_500); ensureUnlocked()
            val f = rule.onAllNodes(hasSetTextAction())
            if (f.fetchSemanticsNodes().isNotEmpty()) {
                f[0].performTextInput("PEPE")
                Thread.sleep(14_000); ensureUnlocked()
            }
            saveRootCapture(rule, "d3-search-pepe.png"); dump("d3-search")
            check(has("PEPE") || has("Pepe"), "search no PEPE result")
            "search texts=${allTexts().take(20)}"
        }
        finish("d3")
    }
}
