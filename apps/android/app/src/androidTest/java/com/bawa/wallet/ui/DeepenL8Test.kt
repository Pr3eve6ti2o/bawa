package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 8: activity, allocation, batch send entry. */
@OptIn(ExperimentalTestApi::class)
class DeepenL8Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l8-activity") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            if (has("Activity")) {
                tapText("Activity"); Thread.sleep(6_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l8-activity.png"); dump("l8-activity")
            for (i in 0..6) {
                if (has("Export")) break
                swipeUp(); Thread.sleep(600)
            }
            saveRootCapture(rule, "l8-activity-scroll.png")
            dump("l8-activity-scroll")
            "export=${has("Export")} texts=${allTexts().take(20)}"
        }
        leg("l8-allocation") {
            tapBottomNav(rule, "Home"); Thread.sleep(3_000); ensureUnlocked()
            // Tap hero total (allocation door) via balance text.
            val bal = allTexts().firstOrNull {
                it.startsWith("$") && it.length < 12
            }
            if (bal != null) {
                runCatching { tapText(bal) }
                Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l8-allocation.png")
            dump("l8-allocation")
            "bal=$bal texts=${allTexts().take(25)}"
        }
        leg("l8-batch") {
            tapBottomNav(rule, "Send"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Send to many")) {
                tapText("Send to many"); Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l8-batch.png"); dump("l8-batch")
            "batch texts=${allTexts().take(25)}"
        }
        finish("l8")
    }
}
