package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** DEEPENING D4: swap/send gates, receive, memecoins/SPL. */
@OptIn(ExperimentalTestApi::class)
class DeepenD4Test : RtBase() {
    private fun ackTerms() {
        if (has("I understand and agree to the terms")) {
            runCatching { tapText("I understand and agree to the terms") }
            Thread.sleep(1_000); ensureUnlocked()
            val cont = listOf("Confirm & Finish", "Continue", "Agree", "I agree", "Done")
                .firstOrNull { has(it) }
            if (cont != null) runCatching { tapText(cont) }
            Thread.sleep(1_500); ensureUnlocked()
        }
    }

    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("d4-swap") {
            tapBottomNav(rule, "Swap"); Thread.sleep(3_000); ensureUnlocked()
            ackTerms()
            saveRootCapture(rule, "d4-swap.png"); dump("d4-swap")
            check(has("Swap"), "swap not shown")
            // Random amount via keypad: 0.0137
            for (k in listOf("0", ".", "0", "1", "3", "7")) {
                runCatching { tapText(k) }
                Thread.sleep(300)
            }
            Thread.sleep(9_000); ensureUnlocked()
            saveRootCapture(rule, "d4-swap-quote.png"); dump("d4-swap-quote")
            "swap texts=${allTexts().take(25)}"
        }
        leg("d4-send-gates") {
            tapBottomNav(rule, "Send"); Thread.sleep(3_000); ensureUnlocked()
            ackTerms()
            saveRootCapture(rule, "d4-send.png"); dump("d4-send")
            check(has("Send"), "send not shown")
            val fields = rule.onAllNodes(hasSetTextAction())
            if (fields.fetchSemanticsNodes().isNotEmpty()) {
                runCatching {
                    fields[0].performClick()
                    fields[0].performTextInput("not-an-address")
                }
                Thread.sleep(2_000); ensureUnlocked()
                saveRootCapture(rule, "d4-send-invalid.png")
                dump("d4-send-invalid")
                for (k in listOf("1")) {
                    runCatching { tapText(k) }
                    Thread.sleep(500)
                }
                Thread.sleep(2_500); ensureUnlocked()
                saveRootCapture(rule, "d4-send-invalid-amount.png")
                dump("d4-send-invalid-amount")
            }
            "send texts=${allTexts().take(25)}"
        }
        leg("d4-receive") {
            tapBottomNav(rule, "Home"); Thread.sleep(2_000); ensureUnlocked()
            tapText("Receive"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "d4-receive.png"); dump("d4-receive")
            check(
                has("Receive") || has("Deposit") || allTexts().any {
                    it.startsWith("0x")
                },
                "receive not shown: ${allTexts().take(20)}",
            )
            // Copy address if a Copy control exists.
            if (has("Copy")) {
                runCatching { tapText("Copy") }
                Thread.sleep(1_000)
                val clip = clipText()
                RtLog.line("d4-receive clip=${clip?.take(12)} len=${clip?.length}")
            }
            "receive texts=${allTexts().take(25)}"
        }
        back()
        leg("d4-pepe-detail") {
            tapBottomNav(rule, "Home"); Thread.sleep(1_500); ensureUnlocked()
            addTokenBase(
                null,
                "0x6982508145454Ce325dDbE47a25d4ec3d2311933",
                "PEPE", "d4pepe",
            )
            check(openHomeToken("PEPE"), "PEPE row not found")
            Thread.sleep(10_000); ensureUnlocked()
            saveRootCapture(rule, "d4-pepe.png"); dump("d4-pepe")
            val tiny = allTexts().filter { it.contains("$0.0") }
            check(tiny.isNotEmpty(), "no tiny price ${allTexts().take(20)}")
            "pepe tiny=$tiny"
        }
        back()
        leg("d4-bonk-spl") {
            tapBottomNav(rule, "Home"); Thread.sleep(1_500); ensureUnlocked()
            addTokenBase(
                "Solana",
                "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
                "BONK", "d4bonk",
            )
            saveRootCapture(rule, "d4-bonk-added.png"); dump("d4-bonk")
            "bonk add flow done texts=${allTexts().take(20)}"
        }
        finish("d4")
    }
}
