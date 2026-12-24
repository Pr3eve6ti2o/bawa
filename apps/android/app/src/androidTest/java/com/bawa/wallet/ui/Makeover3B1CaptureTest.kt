package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/**
 * MAKEOVER III B1 money-path captures (test code only): Home,
 * Send, Receive, Swap, Token — light, then dark via Appearance.
 * Prefix from instrumentation arg "b1prefix" (after-b1-loop1 /
 * after-b1). Run after pm clear; public test mnemonic only.
 * FLAG_SECURE-safe via captureToImage (Makeover3CaptureBase.save).
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B1CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b1prefix") ?: "after-b1"

    private fun tour(suffix: String) {
        val p = prefix()
        Thread.sleep(2_000)
        unlockIfNeeded()
        Thread.sleep(1_000)
        unlockIfNeeded()
        clickText("Portfolio")
        Thread.sleep(2_500)
        save("$p-home$suffix.png")
        log("OK $p-home$suffix")

        clickText("Send")
        Thread.sleep(1_500)
        passGate()
        Thread.sleep(1_500)
        save("$p-send$suffix.png")
        log("OK $p-send$suffix")

        clickText("Receive")
        Thread.sleep(2_500)
        save("$p-receive$suffix.png")
        log("OK $p-receive$suffix")

        clickText("Swap")
        Thread.sleep(1_500)
        passGate()
        Thread.sleep(1_500)
        save("$p-swap$suffix.png")
        log("OK $p-swap$suffix")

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
            // D1 token loaded-state attempt: wait up to
            // 30s for a priced headline (a $ figure) before
            // capturing; skeleton capture stands if the
            // network never prices (recorded, not faked).
            runCatching {
                rule.waitUntil(30_000) {
                    rule.onAllNodesWithText("$", substring = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
            }
            Thread.sleep(2_000)
            save("$p-token$suffix.png")
            log("OK $p-token$suffix")
            back()
        } else {
            log("FAIL token: Ethereum result not found")
            save("$p-token-fail$suffix.png")
        }
    }

    @Test
    fun captureMoneyPathLightAndDark() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        tour("")
        // Dark via Appearance (same route as Step 1 dark subset).
        openSettingsHub()
        clickTag("settings-hub-appearance")
        clickText("Dark")
        back()
        tour("-dark")
        log("DONE b1")
    }
}
