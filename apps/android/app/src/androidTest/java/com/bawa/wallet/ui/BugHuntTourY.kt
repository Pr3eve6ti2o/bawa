package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/** Bug hunt tour Y: home actions deep. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourY : Makeover3CaptureBase() {
    @Test
    fun tourY() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(4_000); save("bh-home-y.png")
        section("bh-home-deposit") {
            clickText("Receive"); Thread.sleep(2_500); save("bh-home-deposit.png")
        }
        section("bh-home-eye") {
            clickTag("home-hide-balances"); Thread.sleep(1_500); save("bh-home-hidden.png")
            clickTag("home-hide-balances"); Thread.sleep(1_500); save("bh-home-shown.png")
        }
        log("BH TOUR Y DONE")
    }
}
