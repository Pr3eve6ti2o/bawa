package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour T: security + currency re-drive. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourT : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourT() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        section("bh-security2") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_200)
            clickTag("settings-hub-security"); Thread.sleep(1_500); save("bh-security2.png")
            scrollUp(); save("bh-security2-2.png")
            scrollUp(); save("bh-security2-3.png")
        }
        section("bh-currency") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_200)
            clickTag("settings-hub-currency"); Thread.sleep(1_500); save("bh-currency.png")
        }
        log("BH TOUR T DONE")
    }
}
