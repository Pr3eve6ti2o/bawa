package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** DEEPENING loop 2: accounts/contacts/watch valid flows,
 *  receive families, DApp view-only, learn search. */
@OptIn(ExperimentalTestApi::class)
class DeepenL2Test : RtBase() {
    private fun openMore(row: String): Boolean {
        // Leave pushed screens only: More root shows the
        // password switch; Home shows Balance. Back from a
        // root would exit the app.
        repeat(2) {
            if (has("Password unlock") || has("Balance")) return@repeat
            runCatching {
                androidx.test.platform.app.InstrumentationRegistry
                    .getInstrumentation()
                    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            }
            Thread.sleep(900); ensureUnlocked()
        }
        tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
        if (!has(row)) return false
        tapText(row); Thread.sleep(3_000); ensureUnlocked()
        return true
    }

    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l2-accounts-add") {
            check(openMore("Accounts"), "accounts not opened")
            if (has("Add account") &&
                !allTexts().any { it.contains("Account 2") }
            ) {
                tapText("Add account"); Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l2-accounts.png"); dump("l2-accounts")
            val has2 = allTexts().any { it.contains("Account 2") }
            // Switch back to Account 1 if Account 2 became current.
            if (has2 && has("Account 1")) {
                runCatching { tapText("Account 1") }
                Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l2-accounts-back.png")
            dump("l2-accounts-back")
            "account2=$has2 texts=${allTexts().take(20)}"
        }
        leg("l2-watch-valid") {
            check(openMore("Accounts"), "accounts not opened")
            for (i in 0..3) {
                if (has("Add watch address")) break
                swipeUp(); Thread.sleep(600)
            }
            if (has("Add watch address")) {
                tapText("Add watch address")
                Thread.sleep(2_500); ensureUnlocked()
                val fields = rule.onAllNodes(hasSetTextAction())
                if (fields.fetchSemanticsNodes().isNotEmpty()) {
                    fields[0].performClick()
                    fields[0].performTextInput(
                        "0x000000000000000000000000000000000000dEaD",
                    )
                }
                Thread.sleep(1_000)
                if (has("Watch this address")) {
                    tapText("Watch this address")
                    Thread.sleep(4_000); ensureUnlocked()
                }
            }
            saveRootCapture(rule, "l2-watch.png"); dump("l2-watch")
            val watchOk = allTexts().any { it.contains("WATCH-ONLY") }
            // Restore: switch to Account 1 (last node; first
            // is the header), then remove the watch entry.
            val nodes = rule.onAllNodesWithText("Account 1")
            val count = nodes.fetchSemanticsNodes().size
            if (count > 0) {
                runCatching { nodes[count - 1].performClick() }
                Thread.sleep(3_500); ensureUnlocked()
            }
            check(openMore("Accounts"), "accounts reopen failed")
            for (i in 0..5) {
                if (has("Remove")) break
                swipeUp(); Thread.sleep(600)
            }
            if (has("Remove")) {
                runCatching { tapText("Remove") }
                Thread.sleep(2_500); ensureUnlocked()
                val confirm = listOf("Remove", "Confirm", "Delete")
                    .firstOrNull { has(it) }
                if (confirm != null) {
                    runCatching { tapText(confirm) }
                    Thread.sleep(2_500); ensureUnlocked()
                }
            }
            saveRootCapture(rule, "l2-watch-removed.png")
            dump("l2-watch-removed")
            "watchOk=$watchOk texts=${allTexts().take(20)}"
        }
        leg("l2-contacts-add") {
            check(openMore("Contacts"), "contacts not opened")
            if (has("Add contact")) {
                tapText("Add contact"); Thread.sleep(2_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l2-contact-form.png")
            dump("l2-contact-form")
            val fields = rule.onAllNodes(hasSetTextAction())
            val n = fields.fetchSemanticsNodes().size
            // Name first, address second (typical order); fill both.
            if (n >= 3) {
                runCatching {
                    fields[0].performClick()
                    fields[0].performTextInput("Test Contact")
                    fields[2].performClick()
                    fields[2].performTextInput(
                        "0x000000000000000000000000000000000000dEaD",
                    )
                }
                Thread.sleep(1_500); ensureUnlocked()
                val save = listOf("Save contact", "Save", "Add contact")
                    .firstOrNull { has(it) }
                if (save != null) {
                    runCatching { tapText(save) }
                    Thread.sleep(3_000); ensureUnlocked()
                }
            }
            saveRootCapture(rule, "l2-contacts.png"); dump("l2-contacts")
            "fields=$n texts=${allTexts().take(25)}"
        }
        leg("l2-receive-families") {
            openMore("Accounts")
            tapBottomNav(rule, "Home"); Thread.sleep(2_000); ensureUnlocked()
            tapText("Receive"); Thread.sleep(3_000); ensureUnlocked()
            // Open asset selector (Ethereum ETH row).
            runCatching { tapText("Ethereum") }
            Thread.sleep(2_500); ensureUnlocked()
            saveRootCapture(rule, "l2-receive-picker.png")
            dump("l2-receive-picker")
            var btc = false
            for (i in 0..6) {
                if (has("Bitcoin")) { btc = true; break }
                swipeUp(); Thread.sleep(600)
            }
            if (btc) {
                runCatching { tapText("Bitcoin") }
                Thread.sleep(3_000); ensureUnlocked()
                saveRootCapture(rule, "l2-receive-btc.png")
                dump("l2-receive-btc")
                if (has("Copy")) {
                    runCatching { tapText("Copy") }
                    Thread.sleep(800)
                    RtLog.line(
                        "l2 btc clip len=${clipText()?.length} " +
                            "prefix=${clipText()?.take(4)}",
                    )
                }
            }
            "btcPicker=$btc texts=${allTexts().take(20)}"
        }
        leg("l2-dapp-open") {
            openMore("Accounts")
            tapBottomNav(rule, "Browser"); Thread.sleep(3_500); ensureUnlocked()
            if (has("Uniswap")) {
                tapText("Uniswap"); Thread.sleep(6_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l2-dapp.png"); dump("l2-dapp")
            "dapp texts=${allTexts().take(25)}"
        }
        leg("l2-learn-search") {
            openMore("Accounts")
            tapBottomNav(rule, "Browser"); Thread.sleep(3_000); ensureUnlocked()
            for (i in 0..4) {
                if (has("All articles")) break
                swipeUp(); Thread.sleep(600)
            }
            saveRootCapture(rule, "l2-learn.png"); dump("l2-learn")
            "learn texts=${allTexts().take(25)}"
        }
        finish("l2")
    }
}
