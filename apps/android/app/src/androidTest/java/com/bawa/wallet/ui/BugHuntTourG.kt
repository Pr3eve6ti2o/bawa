package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour G: settings sub-screens deep scroll + rows. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourG : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    @Test
    fun tourG() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        val subs = listOf(
            "security" to "settings-hub-security",
            "networks" to "settings-hub-networks",
            "advanced" to "settings-hub-advanced",
            "contacts" to "more-contacts",
        )
        for ((name, tag) in subs) {
            section("bh-deep-$name") {
                // Contacts live in More only; the rest are
                // hub rows (openRow dispatches on the tag).
                openRow(tag); Thread.sleep(1_500)
                save("bh-deep-$name.png")
                scrollUp(); save("bh-deep-$name-2.png")
                scrollUp(); save("bh-deep-$name-3.png")
            }
        }
        log("BH TOUR G DONE")
    }
}
