package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour L: home scroll deep, small balances, search. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourL : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourL() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(4_000)
        save("bh-home-loaded.png")
        scrollUp(); save("bh-home-scroll1.png")
        scrollUp(); save("bh-home-scroll2.png")
        scrollUp(); save("bh-home-scroll3.png")
        section("bh-home-search2") {
            clickTag("global-search-entry"); Thread.sleep(1_500); save("bh-home-search2.png")
        }
        log("BH TOUR L DONE")
    }
}
