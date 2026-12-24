package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** Makeover V B2-loop3 + B3 Send + B4 Swap visual loops. */
@OptIn(ExperimentalTestApi::class)
class Makeover5B34CaptureTest : Makeover3CaptureBase() {

    @Test
    fun tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        log("B34 imported")

        section("receive-usdc") {
            clickTag("nav-home"); Thread.sleep(2_000)
            save("b34-loop1-home.png")
            clickTag("home-action-receive"); Thread.sleep(2_500)
            clickTag("receive-asset-selector"); Thread.sleep(1_500)
            save("b34-loop1-receive-selector.png")
            clickText("USDC · Ethereum"); Thread.sleep(2_000)
            save("b34-loop1-receive-usdc.png")
            clickTag("receive-set-amount"); Thread.sleep(1_000)
            save("b34-loop1-receive-amount.png")
        }
        section("send") {
            clickTag("nav-send"); Thread.sleep(2_000)
            passGate()
            save("b34-loop1-send-empty.png")
            rule.onNode(hasSetTextAction())
                .performTextInput("0x000000000000000000000000000000000000dEaD")
            Thread.sleep(1_500)
            clickTag("keypad-1"); clickTag("keypad-dot"); clickTag("keypad-5")
            Thread.sleep(1_500)
            save("b34-loop1-send-filled.png")
        }
        section("swap") {
            clickTag("nav-swap"); Thread.sleep(2_500)
            passGate()
            save("b34-loop1-swap-empty.png")
            clickTag("keypad-1"); Thread.sleep(3_000)
            save("b34-loop1-swap-filled.png")
            clickTag("swap-flip"); Thread.sleep(2_000)
            save("b34-loop1-swap-flipped.png")
        }
        section("dark") {
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-settings"); Thread.sleep(1_500)
            clickTag("settings-hub-appearance"); Thread.sleep(1_000)
            clickText("Dark"); back(); Thread.sleep(1_000)
            clickTag("nav-send"); Thread.sleep(2_000)
            save("b34-loop1-send-dark.png")
            clickTag("nav-swap"); Thread.sleep(2_000)
            save("b34-loop1-swap-dark.png")
            clickTag("nav-home"); Thread.sleep(2_000)
            clickTag("home-action-receive"); Thread.sleep(2_500)
            save("b34-loop1-receive-dark.png")
        }
        log("B34 DONE")
    }
}
