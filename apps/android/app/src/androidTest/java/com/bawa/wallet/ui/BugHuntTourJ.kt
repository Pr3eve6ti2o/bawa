package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour J: More rows, widget-on opens, scan, collectibles. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourJ : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourJ() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        section("bh-more-full") {
            clickTag("nav-more"); Thread.sleep(1_200); save("bh-more-full.png")
            scrollUp(); save("bh-more-full-2.png")
        }
        section("bh-more-nfts") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-nfts"); Thread.sleep(2_000); save("bh-more-nfts.png")
        }
        section("bh-more-positions") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-positions"); Thread.sleep(2_500); save("bh-more-positions.png")
        }
        section("bh-more-scan") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-scan"); Thread.sleep(2_000); save("bh-more-scan.png")
        }
        log("BH TOUR J DONE")
    }
}
