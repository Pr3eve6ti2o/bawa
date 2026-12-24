package com.bawa.wallet.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import org.junit.Test

/** Bug hunt tour S: dark theme Send/Swap/Receive/Settings. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourS : Makeover3CaptureBase() {
    @Test
    fun tourS() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        clickTag("nav-more"); Thread.sleep(1_000)
        clickTag("more-settings"); Thread.sleep(1_200)
        clickTag("settings-hub-appearance"); Thread.sleep(1_500)
        rule.onRoot().performTouchInput { click(Offset(830f, 390f)) }
        Thread.sleep(1_500); save("bh-dark-appearance.png")
        clickTag("nav-send"); Thread.sleep(2_000); save("bh-dark-send.png")
        clickTag("nav-swap"); Thread.sleep(2_000); save("bh-dark-swap.png")
        clickTag("nav-more"); Thread.sleep(1_000)
        clickTag("more-receive"); Thread.sleep(2_500); save("bh-dark-receive.png")
        clickTag("nav-more"); Thread.sleep(1_000)
        clickTag("more-settings"); Thread.sleep(1_500); save("bh-dark-settings.png")
        log("BH TOUR S DONE")
    }
}
