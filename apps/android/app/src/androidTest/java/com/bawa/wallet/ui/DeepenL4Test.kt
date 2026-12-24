package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 4: home completeness timing, settings
 *  networks/appearance, about, activity export entry. */
@OptIn(ExperimentalTestApi::class)
class DeepenL4Test : RtBase() {
    private fun leavePushed() {
        repeat(2) {
            if (has("Password unlock") || has("Balance")) return@repeat
            runCatching {
                androidx.test.platform.app.InstrumentationRegistry
                    .getInstrumentation()
                    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            }
            Thread.sleep(900); ensureUnlocked()
        }
    }

    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l4-home-timing") {
            tapBottomNav(rule, "Home"); Thread.sleep(1_000); ensureUnlocked()
            val t0 = allTexts().take(12)
            Thread.sleep(8_000); ensureUnlocked()
            val t1 = allTexts().take(12)
            saveRootCapture(rule, "l4-home.png"); dump("l4-home")
            "t0=$t0 t8=$t1"
        }
        leg("l4-settings") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "l4-settings.png"); dump("l4-settings")
            "settings texts=${allTexts().take(25)}"
        }
        leg("l4-networks") {
            if (has("Networks")) {
                tapText("Networks"); Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l4-networks.png"); dump("l4-networks")
            val dead = allTexts().any {
                it.contains("Berachain") || it.contains("Fantom")
            }
            check(!dead, "dead chain listed")
            "networks texts=${allTexts().take(30)}"
        }
        leg("l4-about") {
            leavePushed()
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
        leg("l4-activity-export") {
            leavePushed()
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            if (has("Activity")) {
                tapText("Activity"); Thread.sleep(5_000); ensureUnlocked()
            }
            for (i in 0..5) {
                if (has("Export")) break
                swipeUp(); Thread.sleep(600)
            }
            saveRootCapture(rule, "l4-activity.png"); dump("l4-activity")
            "activity exportVisible=${has("Export")} " +
                "texts=${allTexts().take(25)}"
        }
        finish("l4")
    }
}
