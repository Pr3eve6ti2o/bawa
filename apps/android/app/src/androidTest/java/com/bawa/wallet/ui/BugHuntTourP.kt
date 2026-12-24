package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour P: lock wallet, unlock with password. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourP : Makeover3CaptureBase() {
    @Test
    fun tourP() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        section("bh-lock") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_200)
            rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
                .performTouchInput { swipeUp() }
            Thread.sleep(700)
            clickTag("settings-lock"); Thread.sleep(2_500); save("bh-locked.png")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            Thread.sleep(1_500)
            rule.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0]
                .performTextInput("test-password-1")
            Thread.sleep(800); save("bh-unlock-typed.png")
            clickText("Unlock"); Thread.sleep(3_000); save("bh-unlocked.png")
        }
        log("BH TOUR P DONE")
    }
}
