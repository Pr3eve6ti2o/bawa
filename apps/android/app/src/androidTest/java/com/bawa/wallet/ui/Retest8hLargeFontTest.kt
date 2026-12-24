package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** RETEST8H: large-font (font_scale 1.3 set by harness) captures. */
@OptIn(ExperimentalTestApi::class)
class Retest8hLargeFontTest : RtBase() {
    @Test fun largeFont() {
        leg("largefont-home") {
            Thread.sleep(3_000); ensureUnlocked()
            tapBottomNav(rule, "Home"); Thread.sleep(4_000); ensureUnlocked()
            saveRootCapture(rule, "r8-20-home-font13.png"); dump("home-font13")
            check(has("Balance") || has("Home"), "home not shown at font 1.3")
            "home at font_scale 1.3"
        }
        leg("largefont-eth") {
            check(openHomeToken("ETH"), "ETH row not found at font 1.3")
            Thread.sleep(8_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-21-eth-font13.png"); dump("eth-font13")
            check(has("ETH"), "ETH detail not shown at font 1.3")
            "eth detail at font_scale 1.3"
        }
        finish("retest8h-largefont")
    }
}
