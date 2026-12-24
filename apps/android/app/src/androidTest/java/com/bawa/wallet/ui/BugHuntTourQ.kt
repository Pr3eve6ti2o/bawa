package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/** Bug hunt tour Q: create path doors (phrase stays concealed). */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourQ : Makeover3CaptureBase() {
    @Test
    fun tourQ() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        save("bh-welcome2.png")
        section("bh-create-door") {
            clickText("Create new wallet"); Thread.sleep(2_000); save("bh-create-door.png")
        }
        log("BH TOUR Q DONE")
    }
}
