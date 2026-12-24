package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** Bug hunt tour V: token detail re-drive post BUG-006. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourV : Makeover3CaptureBase() {
    @Test
    fun tourV() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(10_000)
        section("bh-token-detail2") {
            clickTag("global-search-entry"); Thread.sleep(1_500)
            rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0]
                .performTextInput("Ethereum")
            Thread.sleep(6_000); save("bh-search-eth.png")
            clickText("Ethereum"); Thread.sleep(10_000); save("bh-token-detail2.png")
        }
        log("BH TOUR V DONE")
    }
}
