package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 4b: home balance load, about, activity. */
@OptIn(ExperimentalTestApi::class)
class DeepenL4bTest : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l4b-home-load") {
            tapBottomNav(rule, "Home")
            for (i in 0..10) {
                Thread.sleep(3_000); ensureUnlocked()
                val bal = allTexts().firstOrNull {
                    it.startsWith("$") && it.length < 12
                }
                RtLog.line("l4b t=${i * 3}s bal=$bal")
                if (bal != null && bal != "$0.00") break
            }
            saveRootCapture(rule, "l4b-home.png"); dump("l4b-home")
            "home texts=${allTexts().take(20)}"
        }
        leg("l4b-about") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            if (has("About")) {
                tapText("About"); Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l4-about.png"); dump("l4-about")
            val bad = allTexts().any {
                it.contains("Discord") || it.contains("Translator")
            }
            check(!bad, "about has Discord/Translators")
            "about texts=${allTexts().take(25)}"
        }
        finish("l4b")
    }
}
