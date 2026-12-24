package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour W: positions + nfts via More. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourW : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourW() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)
        section("bh-positions2") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-positions"); Thread.sleep(3_500); save("bh-positions2.png")
            scrollUp(); save("bh-positions2-2.png")
        }
        section("bh-nfts2") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-nfts"); Thread.sleep(3_500); save("bh-nfts2.png")
        }
        log("BH TOUR W DONE")
    }
}
