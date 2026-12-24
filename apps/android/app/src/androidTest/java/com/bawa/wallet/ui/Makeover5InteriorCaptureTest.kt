package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Makeover V B6/B7: interior tour, light + dark. */
@OptIn(ExperimentalTestApi::class)
class Makeover5InteriorCaptureTest : Makeover3CaptureBase() {

    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(800)
    }

    private fun tour(prefix: String) {
        section("$prefix-home") {
            clickTag("nav-home"); Thread.sleep(3_000)
            save("$prefix-home.png")
            scrollUp(); save("$prefix-home-scrolled.png")
        }
        section("$prefix-nfts") {
            clickTag("nav-nfts"); Thread.sleep(3_000)
            save("$prefix-nfts.png")
        }
        section("$prefix-send") {
            clickTag("nav-send"); Thread.sleep(2_000); passGate()
            save("$prefix-send.png")
        }
        section("$prefix-swap") {
            clickTag("nav-swap"); Thread.sleep(2_500); passGate()
            save("$prefix-swap.png")
        }
        section("$prefix-receive") {
            clickTag("nav-home"); Thread.sleep(1_500)
            clickTag("home-action-receive"); Thread.sleep(2_500)
            save("$prefix-receive.png")
        }
        section("$prefix-more") {
            clickTag("nav-more"); Thread.sleep(1_500)
            save("$prefix-more.png")
            scrollUp(); save("$prefix-more-scrolled.png")
        }
        section("$prefix-activity") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-activity"); Thread.sleep(3_000)
            save("$prefix-activity.png")
        }
        section("$prefix-dapps") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("nav-browser"); Thread.sleep(3_000)
            save("$prefix-dapps.png")
        }
        section("$prefix-accounts") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-accounts"); Thread.sleep(2_000)
            save("$prefix-accounts.png")
        }
        section("$prefix-contacts") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-contacts"); Thread.sleep(2_000)
            save("$prefix-contacts.png")
        }
        section("$prefix-approvals") {
            clickTag("nav-more"); Thread.sleep(1_000); scrollUp()
            clickTag("more-approvals"); Thread.sleep(3_000)
            save("$prefix-approvals.png")
        }
        section("$prefix-settings") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_500)
            save("$prefix-settings.png")
            scrollUp(); save("$prefix-settings-scrolled.png")
        }
        section("$prefix-security") {
            clickTag("settings-hub-security"); Thread.sleep(1_500)
            save("$prefix-security.png")
            scrollUp(); scrollUp()
            save("$prefix-security-widget.png")
            back()
        }
    }

    @Test
    fun interiorTour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("interior-welcome.png")
        importWallet()
        log("INTERIOR imported")
        tour("interior-light")
        section("to-dark") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_500)
            clickTag("settings-hub-appearance"); Thread.sleep(1_000)
            clickText("Dark"); back(); Thread.sleep(1_000)
        }
        tour("interior-dark")
        log("INTERIOR DONE")
    }
}
