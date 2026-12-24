package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** Makeover V: watch session + empty states with drawn owl. */
@OptIn(ExperimentalTestApi::class)
class Makeover5WatchCaptureTest : Makeover3CaptureBase() {

    @Test
    fun tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        section("watch-session") {
            clickTag("welcome-watch"); Thread.sleep(1_500)
            val inputs = rule.onAllNodes(hasSetTextAction())
            inputs[0].performTextInput("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")
            Thread.sleep(1_000)
            clickTag("watch-add"); Thread.sleep(4_000)
            save("watch-session-home.png")
            clickTag("nav-send"); Thread.sleep(2_000)
            save("watch-session-send.png")
        }
        log("WATCH DONE")
    }
}
