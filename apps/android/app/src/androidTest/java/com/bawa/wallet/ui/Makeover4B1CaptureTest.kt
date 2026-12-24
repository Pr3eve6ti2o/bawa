package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/**
 * MAKEOVER IV B1 money-path captures (test code only): Home,
 * Send (+filled amount), Receive, Swap (+filled amount), Token
 * — light, then dark via Appearance. Prefix from instrumentation
 * arg "prefix" (before-b1 / after-b1-loop1 / after-b1). Run
 * after pm clear; public test mnemonic only, never real funds.
 * FLAG_SECURE-safe via captureToImage (Makeover3CaptureBase.save).
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B1CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("prefix") ?: "after-b1"

    private fun tour(suffix: String) {
        val p = prefix()
        unlockIfNeeded()
        clickText("Portfolio")
        Thread.sleep(6_000)
        save("$p-home$suffix.png")
        log("OK $p-home$suffix")
        // Populated asset rows: expand the collapsed
        // small/zero group, capture, collapse again.
        runCatching {
            clickTag("home-small-balances")
            Thread.sleep(2_000)
            save("$p-home-expanded$suffix.png")
            log("OK $p-home-expanded$suffix")
            clickTag("home-small-balances")
            Thread.sleep(1_000)
        }

        section("send$suffix") {
            clickText("Send")
            Thread.sleep(1_500)
            passGate()
            Thread.sleep(1_500)
            save("$p-send$suffix.png")
            log("OK $p-send$suffix")
            // Filled amount state via the house keypad.
            runCatching {
                clickText("1")
                clickText(".")
                clickText("5")
                Thread.sleep(1_500)
                save("$p-send-filled$suffix.png")
                log("OK $p-send-filled$suffix")
            }
            clickText("Portfolio")
        }

        section("receive$suffix") {
            clickText("Receive")
            Thread.sleep(3_000)
            save("$p-receive$suffix.png")
            log("OK $p-receive$suffix")
            clickText("Portfolio")
        }

        section("swap$suffix") {
            clickText("Swap")
            Thread.sleep(1_500)
            passGate()
            Thread.sleep(2_000)
            save("$p-swap$suffix.png")
            log("OK $p-swap$suffix")
            runCatching {
                clickText("1")
                Thread.sleep(3_000)
                save("$p-swap-filled$suffix.png")
                log("OK $p-swap-filled$suffix")
            }
            clickText("Portfolio")
        }

        section("token$suffix") {
            unlockIfNeeded()
            clickText("Portfolio")
            Thread.sleep(1_500)
            clickTag("global-search-entry")
            Thread.sleep(2_000)
            rule.onNodeWithTag("global-search-field")
                .performTextInput("Ethereum")
            Thread.sleep(3_000)
            val eth = rule.onAllNodesWithText("Ethereum")
            if (eth.fetchSemanticsNodes().size > 1) {
                eth[1].performClick()
                runCatching {
                    rule.waitUntil(30_000) {
                        rule.onAllNodesWithText("$", substring = true)
                            .fetchSemanticsNodes().isNotEmpty()
                    }
                }
                Thread.sleep(3_000)
                save("$p-token$suffix.png")
                log("OK $p-token$suffix")
                back()
            } else {
                log("FAIL token$suffix: Ethereum result not found")
                save("$p-token-fail$suffix.png")
            }
        }
    }

    @Test
    fun captureMoneyPathLightAndDark() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        tour("")
        openSettingsHub()
        clickTag("settings-hub-appearance")
        clickText("Dark")
        back()
        tour("-dark")
        log("DONE ${prefix()}")
    }
}
