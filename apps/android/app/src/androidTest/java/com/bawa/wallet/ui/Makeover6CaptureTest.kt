package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Makeover VI: Home (no Held/Zero), Browser nav, More, Receive QR. */
@OptIn(ExperimentalTestApi::class)
class Makeover6CaptureTest : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(800)
    }

    @Test
    fun m6Tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("m6-welcome.png")
        importWallet()
        log("M6 imported")

        section("home") {
            clickTag("nav-home"); Thread.sleep(3_000)
            save("m6-home.png")
            log("M6 heldVisible=${hasTextNow("Held")} zeroVisible=${hasTextNow("Zero")}")
            scrollUp()
            save("m6-home-scrolled.png")
        }
        section("browser") {
            clickTag("nav-browser"); Thread.sleep(2_500)
            save("m6-browser.png")
            scrollUp()
            save("m6-browser-scrolled.png")
        }
        section("receive") {
            clickTag("nav-home"); Thread.sleep(1_500)
            clickTag("home-action-receive"); Thread.sleep(2_500)
            save("m6-receive-eth.png")
            clickTag("receive-qr-inspect"); Thread.sleep(1_500)
            save("m6-receive-qr-enlarged.png")
            clickText("Close"); Thread.sleep(1_000)
        }
        section("more") {
            clickTag("nav-more"); Thread.sleep(1_500)
            save("m6-more.png")
            scrollUp()
            save("m6-more-scrolled.png")
            log("M6 moreNfts=${hasTextNow("NFTs")} morePositions=${hasTextNow("Positions")}")
        }
        section("dark") {
            clickTag("more-settings"); Thread.sleep(1_500)
            runCatching { clickTag("settings-hub-appearance") }
            if (!hasTextNow("Dark")) clickText("Appearance")
            Thread.sleep(1_000)
            clickText("Dark"); back()
            clickTag("nav-home"); Thread.sleep(2_000)
            save("m6-home-dark.png")
            clickTag("nav-browser"); Thread.sleep(2_000)
            save("m6-browser-dark.png")
            clickTag("nav-home"); Thread.sleep(1_000)
            clickTag("home-action-receive"); Thread.sleep(2_500)
            save("m6-receive-dark.png")
        }
        log("M6 DONE")
    }
}
