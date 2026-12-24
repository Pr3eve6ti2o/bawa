package com.bawa.wallet.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour F: Send/Swap forms past the gate, every control. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourF : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    private fun passScamGate() {
        if (hasTextNow("I understand and agree to the terms")) {
            clickText("I understand and agree to the terms")
            Thread.sleep(800)
            rule.onRoot().performTouchInput { click(Offset(540f, 1645f)) }
            Thread.sleep(1_500)
        }
    }

    @Test
    fun tourF() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        clickTag("nav-send"); Thread.sleep(2_000)
        passScamGate()
        save("bh-send-form.png")
        scrollUp(); save("bh-send-form-scrolled.png")
        section("bh-send-asset") {
            clickText("ETH"); Thread.sleep(1_500); save("bh-send-asset-picker.png")
        }
        clickTag("nav-swap"); Thread.sleep(2_500)
        passScamGate()
        save("bh-swap-form.png")
        scrollUp(); save("bh-swap-form-scrolled.png")
        section("bh-swap-from") {
            clickText("ETH"); Thread.sleep(1_500); save("bh-swap-from-picker.png")
        }
        log("BH TOUR F DONE")
    }
}
