package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour I: token detail actions + receive variants. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourI : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourI() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)
        section("bh-token-detail") {
            clickText("Ethereum"); Thread.sleep(2_500); save("bh-token-detail.png")
            scrollUp(); save("bh-token-detail-2.png")
            scrollUp(); save("bh-token-detail-3.png")
        }
        section("bh-receive") {
            clickText("Receive"); Thread.sleep(2_000); save("bh-receive.png")
            scrollUp(); save("bh-receive-2.png")
        }
        log("BH TOUR I DONE")
    }
}
