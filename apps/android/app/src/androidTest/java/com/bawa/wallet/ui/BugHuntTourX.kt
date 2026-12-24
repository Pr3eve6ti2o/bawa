package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour X: scan door. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourX : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourX() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)
        section("bh-scan2") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-scan"); Thread.sleep(2_500); save("bh-scan2.png")
        }
        log("BH TOUR X DONE")
    }
}
