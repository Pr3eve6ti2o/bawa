package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour N: search to BTC NonEVM detail + receive QR. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourN : Makeover3CaptureBase() {
    @Test
    fun tourN() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(4_000)
        section("bh-search-btc") {
            clickTag("global-search-entry"); Thread.sleep(1_500)
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0]
                .performTextInput("Bitcoin")
            Thread.sleep(9_000); save("bh-search-btc.png")
            clickTag("global-search-nonevm-BTC"); Thread.sleep(2_500); save("bh-btc-detail.png")
        }
        section("bh-btc-receive") {
            clickTag("nonevm-receive-open"); Thread.sleep(2_000); save("bh-btc-receive.png")
        }
        section("bh-btc-send") {
            clickTag("nonevm-send-open"); Thread.sleep(2_000); save("bh-btc-send.png")
        }
        log("BH TOUR N DONE")
    }
}
