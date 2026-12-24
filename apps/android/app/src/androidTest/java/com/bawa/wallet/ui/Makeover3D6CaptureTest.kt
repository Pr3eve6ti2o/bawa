package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/**
 * MAKEOVER III Step 4 D6: performance + polish recaptures
 * on the REAL app (existing test wallet, unlocked in
 * place; no mnemonic entered, nothing broadcast).
 * Key screens after the D6 fixes: home (edge alignment),
 * home zero-balances expanded (scroll surface), Send
 * (field hairline + control radius), Receive (concentric
 * address box), Swap, Settings. The scroll leg swipes the
 * expanded home list so an external gfxinfo dump measures
 * the same surface the fragment reports.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D6CaptureTest : Makeover3CaptureBase() {

    private fun shot(name: String) {
        Thread.sleep(900)
        save("after-d6-$name.png")
        log("OK after-d6-$name")
    }

    @Test
    fun captureD6KeyScreensAndScroll() {
        Thread.sleep(2_000)
        unlockIfNeeded()
        Thread.sleep(1_500)
        if (hasTextNow("Portfolio")) clickText("Portfolio")
        rule.waitForHomeTotal(30_000)
        // Wait for the asset rows to settle (zero-balance
        // group present), not just the hero.
        runCatching {
            rule.waitUntilExactlyOneExists(
                hasText("Zero balances", substring = true), 30_000,
            )
        }
        Thread.sleep(2_000)
        shot("home")
        // Expand zero balances: the long scroll surface.
        runCatching {
            clickText("Zero balances")
            Thread.sleep(1_500)
            shot("home-zero-expanded")
            // Scroll leg for frame stats (external gfxinfo).
            repeat(6) {
                rule.onRoot().performTouchInput { swipeUp() }
                Thread.sleep(700)
            }
            repeat(6) {
                rule.onRoot().performTouchInput { swipeDown() }
                Thread.sleep(700)
            }
            log("OK d6-scroll-leg")
            shot("home-after-scroll")
        }.onFailure { log("FAIL d6-zero-scroll: $it") }
        clickText("Send")
        Thread.sleep(1_500)
        if (hasTextNow("I understand and agree")) {
            runCatching {
                rule.onNodeWithTag("scam-gate-checkbox")
                    .performTouchInput { click(center) }
                Thread.sleep(500)
                clickTag("scam-gate-confirm")
            }
            Thread.sleep(1_000)
        }
        shot("send")
        clickText("Receive")
        Thread.sleep(2_000)
        shot("receive")
        clickText("Swap")
        Thread.sleep(1_500)
        if (hasTextNow("I understand and agree")) {
            runCatching {
                rule.onNodeWithTag("scam-gate-checkbox")
                    .performTouchInput { click(center) }
                Thread.sleep(500)
                clickTag("scam-gate-confirm")
            }
            Thread.sleep(1_000)
        }
        shot("swap")
        clickText("Settings")
        Thread.sleep(1_500)
        shot("settings")
        log("DONE d6-captures")
    }
}
