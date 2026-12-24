package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/**
 * MAKEOVER III F0 after-captures (test code only): Welcome,
 * Home and Send on the one-kit foundation, same drive as
 * the Step 1 before-captures so the pair is comparable.
 * Run after pm clear; imports the public test mnemonic
 * only, never real funds. FLAG_SECURE-safe via in-test
 * captureToImage (Makeover3CaptureBase.save).
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3F0CaptureTest : Makeover3CaptureBase() {

    @Test
    fun captureWelcomeHomeSendAfterF0() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_500)
        save("after-f0-welcome.png")
        log("OK after-f0-welcome")

        importWallet()
        Thread.sleep(2_000)
        save("after-f0-home.png")
        log("OK after-f0-home")

        clickText("Send")
        Thread.sleep(2_000)
        passGate()
        Thread.sleep(1_000)
        save("after-f0-send.png")
        log("OK after-f0-send")
    }
}
