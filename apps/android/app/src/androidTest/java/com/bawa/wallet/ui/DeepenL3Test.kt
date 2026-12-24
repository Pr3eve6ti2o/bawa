package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 3: positions, approvals rescan, BONK SPL
 *  detail, swap pair picker, networks list. */
@OptIn(ExperimentalTestApi::class)
class DeepenL3Test : RtBase() {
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

    private fun openMore(row: String): Boolean {
        leavePushed()
        tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
        if (!has(row)) return false
        tapText(row); Thread.sleep(3_500); ensureUnlocked()
        return true
    }

    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l3-positions") {
            check(openMore("Positions"), "positions not opened")
            saveRootCapture(rule, "l3-positions.png"); dump("l3-positions")
            "positions texts=${allTexts().take(25)}"
        }
        leg("l3-approvals-rescan") {
            check(openMore("Token approvals"), "approvals not opened")
            Thread.sleep(6_000); ensureUnlocked()
            saveRootCapture(rule, "l3-approvals.png"); dump("l3-approvals")
            if (has("Base")) {
                runCatching { tapText("Base") }
                Thread.sleep(6_000); ensureUnlocked()
                saveRootCapture(rule, "l3-approvals-base.png")
                dump("l3-approvals-base")
            }
            "approvals texts=${allTexts().take(25)}"
        }
        leg("l3-bonk-detail") {
            leavePushed()
            tapBottomNav(rule, "Home"); Thread.sleep(2_500); ensureUnlocked()
            check(openHomeToken("BONK"), "BONK row not found")
            Thread.sleep(9_000); ensureUnlocked()
            saveRootCapture(rule, "l3-bonk.png"); dump("l3-bonk")
            val tiny = allTexts().filter { it.contains("$0.0") }
            "bonk tiny=$tiny texts=${allTexts().take(20)}"
        }
        leg("l3-swap-picker") {
            leavePushed()
            tapBottomNav(rule, "Swap"); Thread.sleep(3_000); ensureUnlocked()
            if (has("USDC")) {
                runCatching { tapText("USDC") }
                Thread.sleep(3_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l3-swap-picker.png")
            dump("l3-swap-picker")
            "picker texts=${allTexts().take(25)}"
        }
        leg("l3-networks") {
            check(openMore("Settings"), "settings not opened")
            if (has("Networks")) {
                tapText("Networks"); Thread.sleep(3_500); ensureUnlocked()
            }
            saveRootCapture(rule, "l3-networks.png"); dump("l3-networks")
            val dead = allTexts().any {
                it.contains("Berachain") || it.contains("Fantom")
            }
            check(!dead, "dead chain still listed")
            "networks texts=${allTexts().take(30)}"
        }
        finish("l3")
    }
}
