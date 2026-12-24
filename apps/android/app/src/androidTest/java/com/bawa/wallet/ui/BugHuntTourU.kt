package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour U: accounts + networks deep. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourU : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourU() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        section("bh-accounts2") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-accounts"); Thread.sleep(2_000); save("bh-accounts2.png")
            scrollUp(); save("bh-accounts2-2.png")
        }
        section("bh-networks2") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_200)
            clickTag("settings-hub-networks"); Thread.sleep(2_000); save("bh-networks2.png")
            scrollUp(); save("bh-networks2-2.png")
        }
        log("BH TOUR U DONE")
    }
}
