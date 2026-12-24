package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/** Bug hunt tour Z: nav sweep all five tabs. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourZ : Makeover3CaptureBase() {
    @Test
    fun tourZ() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(4_000); save("bh-nav-home.png")
        clickTag("nav-send"); Thread.sleep(2_000); save("bh-nav-send.png")
        clickTag("nav-swap"); Thread.sleep(2_000); save("bh-nav-swap.png")
        clickTag("nav-browser"); Thread.sleep(2_500); save("bh-nav-browser.png")
        clickTag("nav-more"); Thread.sleep(2_000); save("bh-nav-more.png")
        clickTag("nav-home"); Thread.sleep(2_000); save("bh-nav-home2.png")
        log("BH TOUR Z DONE")
    }
}
