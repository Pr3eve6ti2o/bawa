package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 9: allocation sheet, batch send. */
@OptIn(ExperimentalTestApi::class)
class DeepenL9Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l9-allocation") {
            tapBottomNav(rule, "Home"); Thread.sleep(4_000); ensureUnlocked()
            val bal = allTexts().firstOrNull {
                it.startsWith("$") && it.length < 12
            }
            if (bal != null) {
                runCatching { tapText(bal) }
                Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l9-allocation.png")
            dump("l9-allocation")
            "bal=$bal texts=${allTexts().take(25)}"
        }
        leg("l9-batch") {
            tapBottomNav(rule, "Send"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Send to many")) {
                tapText("Send to many"); Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l9-batch.png"); dump("l9-batch")
            "batch texts=${allTexts().take(25)}"
        }
        finish("l9")
    }
}
