package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import org.junit.Test

/** Makeover V B2: Receive + token icons visual loop. */
@OptIn(ExperimentalTestApi::class)
class Makeover5B2CaptureTest : Makeover3CaptureBase() {

    @Test
    fun b2Tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        log("B2 imported")

        section("home-loop3") {
            clickTag("nav-home"); Thread.sleep(3_000)
            save("b2-loop3-home.png")
        }
        section("receive-eth") {
            clickTag("home-action-receive"); Thread.sleep(2_500)
            save("b2-loop3-receive-entry.png")
            if (rule.onAllNodes(hasTestTag("receive-asset-selector"))
                    .fetchSemanticsNodes().isEmpty()
            ) {
                clickText("ETH"); Thread.sleep(2_000)
            }
            save("b2-loop3-receive-eth.png")
            clickTag("receive-qr-inspect"); Thread.sleep(1_500)
            save("b2-loop3-receive-qr-enlarged.png")
            clickText("Close"); Thread.sleep(1_000)

            clickTag("receive-asset-selector"); Thread.sleep(1_500)
            save("b2-loop3-receive-selector.png")
            clickText("USDC · Ethereum"); Thread.sleep(2_000)
            save("b2-loop3-receive-usdc.png")

            clickTag("receive-set-amount"); Thread.sleep(1_000)
            save("b2-loop3-receive-amount.png")
        }
        section("receive-dark") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_500)
            clickTag("settings-hub-appearance"); Thread.sleep(1_000)
            clickText("Dark"); back(); Thread.sleep(1_000)
            clickTag("nav-home"); Thread.sleep(2_000)
            save("b2-loop3-home-dark.png")
            clickTag("home-action-receive"); Thread.sleep(2_500)
            save("b2-loop3-receive-dark.png")
        }
        log("B2 DONE")
    }
}
