package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** DEEPENING D8: security gates — lock, wrong password,
 *  forgot password, password switch presence. */
@OptIn(ExperimentalTestApi::class)
class DeepenD8Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("d8-more-security") {
            tapBottomNav(rule, "More"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "d8-more.png"); dump("d8-more")
            "more texts=${allTexts().take(30)}"
        }
        leg("d8-lock-wrong-forgot") {
            // Lock lives in Settings hub.
            if (has("Settings")) {
                tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "d8-settings.png"); dump("d8-settings")
            var locked = false
            for (i in 0..4) {
                val lock = listOf("Lock wallet now", "Lock now", "Lock wallet", "Lock")
                    .firstOrNull { has(it) }
                if (lock != null) {
                    // Direct click: tapText auto-unlocks after.
                    runCatching {
                        rule.onAllNodesWithText(lock)[0].performClick()
                    }
                    Thread.sleep(2_500)
                    locked = has("Welcome back") || has("Forgot password?")
                    if (locked) break
                }
                swipeUp(); Thread.sleep(800)
            }
            saveRootCapture(rule, "d8-locked.png"); dump("d8-locked")
            check(locked, "lock screen not reached: ${allTexts().take(20)}")
            // Wrong password must be rejected, stay locked.
            val fields = rule.onAllNodes(hasSetTextAction())
            if (fields.fetchSemanticsNodes().isNotEmpty()) {
                runCatching {
                    fields[0].performClick()
                    fields[0].performTextInput("wrong-password-9")
                }
                Thread.sleep(1_000)
                val unlock = listOf("Unlock", "Continue", "Open wallet")
                    .firstOrNull { has(it) }
                if (unlock != null) runCatching {
                    rule.onAllNodesWithText(unlock)[0].performClick()
                }
                Thread.sleep(3_000)
            }
            saveRootCapture(rule, "d8-wrong.png"); dump("d8-wrong")
            check(
                has("Welcome back") || has("Forgot password?") ||
                    allTexts().any { it.contains("wrong", true) },
                "wrong password not rejected: ${allTexts().take(20)}",
            )
            // Forgot password: honest cannot-reset screen.
            if (has("Forgot password?")) {
                rule.onAllNodesWithText("Forgot password?")[0]
                    .performClick()
                Thread.sleep(2_500)
                saveRootCapture(rule, "d8-forgot.png"); dump("d8-forgot")
                val honest = allTexts().any {
                    it.contains("recovery phrase", true) ||
                        it.contains("cannot", true) ||
                        it.contains("can't", true)
                }
                check(honest, "forgot screen not honest: ${allTexts()}")
                back(); Thread.sleep(1_500)
            }
            ensureUnlocked()
            Thread.sleep(2_000)
            "unlocked again texts=${allTexts().take(15)}"
        }
        finish("d8")
    }
}
