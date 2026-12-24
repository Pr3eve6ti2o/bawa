package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour D: More rows/toggles + Activity + Accounts. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourD : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    private fun tap(name: String, block: () -> Unit) {
        section("bh-$name") {
            block()
            Thread.sleep(1_800)
            save("bh-$name.png")
            log("BH $name landed")
        }
    }

    @Test
    fun tourD() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        clickTag("nav-more"); Thread.sleep(1_500)
        save("bh-more-full.png")
        scrollUp(); save("bh-more-full-scrolled.png")

        // Capture names are the current row tags (the old
        // "-open" suffix names no row in the current IA).
        val rows = listOf(
            "more-activity" to "more-activity",
            "more-accounts" to "more-accounts",
            "more-contacts" to "more-contacts",
            "more-approvals" to "more-approvals",
            "more-nfts" to "more-nfts",
            "more-positions" to "more-positions",
        )
        for ((name, tag) in rows) {
            clickTag("nav-more"); Thread.sleep(1_200)
            scrollUp()
            tap(name) { clickTag(tag) }
            scrollUp(); save("bh-$name-scrolled.png")
        }
        log("BH TOUR D DONE")
    }
}
