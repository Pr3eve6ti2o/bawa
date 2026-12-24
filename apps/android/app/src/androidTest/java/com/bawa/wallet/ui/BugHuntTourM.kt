package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour M: zero group expand, NonEVM detail/receive. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourM : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0].performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourM() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(4_000)
        section("bh-zero-expand") {
            clickTag("home-small-balances"); Thread.sleep(1_500); save("bh-zero-expand.png")
            scrollUp(); save("bh-zero-expand-2.png")
        }
        section("bh-btc-detail") {
            repeat(14) { scrollUp() }; clickText("BTC"); Thread.sleep(2_500); save("bh-btc-detail.png")
            scrollUp(); save("bh-btc-detail-2.png")
        }
        section("bh-btc-receive") {
            clickTag("nonevm-receive-open"); Thread.sleep(2_000); save("bh-btc-receive.png")
        }
        log("BH TOUR M DONE")
    }
}
