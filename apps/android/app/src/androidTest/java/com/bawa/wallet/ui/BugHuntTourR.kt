package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/** Bug hunt tour R: receive, add token, contacts. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourR : Makeover3CaptureBase() {
    @Test
    fun tourR() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)
        section("bh-receive2") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-receive"); Thread.sleep(2_500); save("bh-receive2.png")
        }
        section("bh-add-token") {
            clickTag("home-add-token"); Thread.sleep(2_000); save("bh-add-token.png")
        }
        section("bh-contacts2") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-contacts"); Thread.sleep(2_000); save("bh-contacts2.png")
        }
        log("BH TOUR R DONE")
    }
}
