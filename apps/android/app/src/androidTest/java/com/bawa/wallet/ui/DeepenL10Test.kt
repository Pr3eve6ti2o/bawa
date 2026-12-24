package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 10: security & privacy, advanced. */
@OptIn(ExperimentalTestApi::class)
class DeepenL10Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l10-security") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Security & privacy")) {
                tapText("Security & privacy")
                Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l10-security.png"); dump("l10-security")
            for (i in 0..4) { swipeUp(); Thread.sleep(500) }
            saveRootCapture(rule, "l10-security-scroll.png")
            dump("l10-security-scroll")
            "security texts=${allTexts().take(30)}"
        }
        leg("l10-advanced") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Advanced")) {
                tapText("Advanced"); Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l10-advanced.png"); dump("l10-advanced")
            "advanced texts=${allTexts().take(30)}"
        }
        finish("l10")
    }
}
