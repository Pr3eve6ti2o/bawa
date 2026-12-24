package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour O: activity, approvals, browser deep. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourO : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())
            .fetchSemanticsNodes().firstOrNull()?.let {
                rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
                    .performTouchInput { swipeUp() }
            }
        Thread.sleep(700)
    }

    @Test
    fun tourO() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        Thread.sleep(3_000)
        section("bh-activity2") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-activity"); Thread.sleep(3_000); save("bh-activity2.png")
            scrollUp(); save("bh-activity2-2.png")
        }
        section("bh-approvals2") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-approvals"); Thread.sleep(3_000); save("bh-approvals2.png")
        }
        section("bh-browser2") {
            clickTag("nav-browser"); Thread.sleep(2_500); save("bh-browser2.png")
            scrollUp(); save("bh-browser2-2.png")
            scrollUp(); save("bh-browser2-3.png")
        }
        log("BH TOUR O DONE")
    }
}
