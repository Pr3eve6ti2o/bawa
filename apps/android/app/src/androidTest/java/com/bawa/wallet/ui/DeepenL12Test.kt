package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 12: appearance/currency settings sheets. */
@OptIn(ExperimentalTestApi::class)
class DeepenL12Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l12-appearance") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Appearance")) {
                tapText("Appearance"); Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l12-appearance.png")
            dump("l12-appearance")
            "appearance texts=${allTexts().take(25)}"
        }
        leg("l12-currency") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Currency")) {
                tapText("Currency"); Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l12-currency.png"); dump("l12-currency")
            "currency texts=${allTexts().take(25)}"
        }
        finish("l12")
    }
}
