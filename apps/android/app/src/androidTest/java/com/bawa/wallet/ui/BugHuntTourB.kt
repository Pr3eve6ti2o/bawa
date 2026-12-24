package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Test

/** Bug hunt tour B: Send + Swap + Receive controls. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourB : Makeover3CaptureBase() {
    private fun scrollUp() {
        // Batch 10: a sheet/dialog adds a second root and
        // onRoot() touch injection fails the whole tour;
        // scrolling is best-effort capture dressing.
        runCatching { rule.onRoot().performTouchInput { swipeUp() } }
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
    fun tourB() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()

        clickTag("nav-send"); Thread.sleep(2_500)
        save("bh-send-gate.png")
        tap("send-gate-ack") { clickText("I understand and agree to the terms") }
        tap("send-gate-continue") { rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(540f, 1645f)) } }
        save("bh-send.png")
        tap("send-asset-picker") { clickText("ETH") }
        clickTag("nav-send"); Thread.sleep(1_200)
        scrollUp(); save("bh-send-scrolled.png")

        clickTag("nav-swap"); Thread.sleep(3_000)
        save("bh-swap-gate.png")
        if (hasTextNow("I understand and agree to the terms")) {
            tap("swap-gate-ack") { clickText("I understand and agree to the terms") }
            tap("swap-gate-continue") { rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(540f, 1645f)) } }
        }
        save("bh-swap.png")
        tap("swap-flip") { clickText("⇅") }
        scrollUp(); save("bh-swap-scrolled.png")

        clickTag("nav-home"); Thread.sleep(1_200)
        tap("receive-open") { clickText("Receive") }
        tap("receive-selector") { clickText("Ethereum") }
        scrollUp(); save("bh-receive-selector-scrolled.png")
        tap("receive-copy") { clickText("Copy") }
        tap("receive-share") { clickText("Share") }
        backKey(); Thread.sleep(800)
        log("BH TOUR B DONE")
    }
}
