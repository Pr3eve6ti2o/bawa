package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 2b: receive families, DApp, learn. */
@OptIn(ExperimentalTestApi::class)
class DeepenL2bTest : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l2b-receive-btc") {
            tapBottomNav(rule, "Home"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Receive"); Thread.sleep(3_000); ensureUnlocked()
            runCatching { tapText("Ethereum") }
            Thread.sleep(2_500); ensureUnlocked()
            saveRootCapture(rule, "l2-receive-picker.png")
            dump("l2-receive-picker")
            var btc = false
            for (i in 0..8) {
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
        leg("l2b-dapp") {
            tapBottomNav(rule, "Browser"); Thread.sleep(3_500); ensureUnlocked()
            if (has("Uniswap")) {
                tapText("Uniswap"); Thread.sleep(7_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l2-dapp.png"); dump("l2-dapp")
            "dapp texts=${allTexts().take(25)}"
        }
        leg("l2b-learn") {
            tapBottomNav(rule, "Browser"); Thread.sleep(3_000); ensureUnlocked()
            for (i in 0..5) {
                if (has("All articles")) break
                swipeUp(); Thread.sleep(600)
            }
            saveRootCapture(rule, "l2-learn.png"); dump("l2-learn")
            "learn texts=${allTexts().take(25)}"
        }
        finish("l2b")
    }
}
