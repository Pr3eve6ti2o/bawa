package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Makeover V B6 loop 2: token, security, unlock, positions. */
@OptIn(ExperimentalTestApi::class)
class Makeover5Interior2CaptureTest : Makeover3CaptureBase() {

    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(800)
    }

    @Test
    fun tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        log("INTERIOR2 imported")

        section("token") {
            clickTag("nav-home"); Thread.sleep(3_000)
            clickText("Abstract"); Thread.sleep(3_000)
            save("interior2-token.png")
            scrollUp(); save("interior2-token-scrolled.png")
            backKey(); Thread.sleep(1_000)
        }
        section("positions") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-positions"); Thread.sleep(4_000)
            save("interior2-positions.png")
        }
        section("security") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_500)
            clickTag("settings-hub-security"); Thread.sleep(1_500)
            save("interior2-security.png")
            scrollUp(); scrollUp(); Thread.sleep(500)
            save("interior2-security-widget.png")
            back(); Thread.sleep(1_000)
        }
        section("licences") {
            scrollUp(); scrollUp(); Thread.sleep(500)
            save("interior2-settings-bottom.png")
        }
        section("unlock") {
            clickText("Lock wallet now"); Thread.sleep(2_500)
            save("interior2-unlock.png")
        }
        log("INTERIOR2 DONE")
    }
}
