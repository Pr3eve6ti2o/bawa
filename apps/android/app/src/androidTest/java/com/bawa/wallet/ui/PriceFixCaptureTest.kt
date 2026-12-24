package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/**
 * Price resilience device proof (15 Dec 2026), three
 * phases driven by adb network toggling between runs
 * (no pm clear between phases — the vault and price
 * cache must survive):
 *  1. online: import public test mnemonic, live prices.
 *  2. offline: relaunch; cached prices must STAND (the
 *     pre-fix build blanked every row), honest banner.
 *  3. online again: Retry/pull-refresh recovers, banner
 *     clears, live prices return.
 * Captures + presence logs are the evidence.
 */
@OptIn(ExperimentalTestApi::class)
class PriceFixCaptureTest : Makeover3CaptureBase() {

    private fun expandZero() {
        if (hasTextNow("Zero balances")) {
            runCatching { clickText("Zero balances") }
            Thread.sleep(2_000)
        }
    }

    @Test
    fun phase1Online() {
        if (hasTextNow("Create new wallet")) {
            importWallet()
        } else {
            unlockIfNeeded()
        }
        Thread.sleep(8_000) // balances + prices settle
        expandZero()
        save("pf-home-online.png")
        log("PF online dollar=${hasTextNow("$")} staleBanner=${hasTextNow("Couldn't update prices")}")
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(800)
        save("pf-home-online-scrolled.png")
        // Token detail live price + chart.
        val tapped = runCatching { clickText("Ethereum"); true }.getOrDefault(false)
        var waited = 0
        while (waited < 40_000 && !hasTextNow("$")) {
            Thread.sleep(2_000); waited += 2_000
        }
        log("PF token tapped=$tapped priceWaitedMs=$waited dollar=${hasTextNow("$")}")
        save("pf-token-detail.png")
        log("PF phase1 DONE")
    }

    @Test
    fun phase2Offline() {
        unlockIfNeeded()
        Thread.sleep(15_000) // refresh attempts fail offline
        expandZero()
        save("pf-home-offline.png")
        log(
            "PF offline dollar=${hasTextNow("$")} " +
                "pricesBanner=${hasTextNow("Couldn't update prices")} " +
                "refreshBanner=${hasTextNow("Couldn't refresh")}",
        )
        log("PF offline zeroHeader=${hasTextNow("Zero balances")}")
        for (i in 0 until 4) {
            rule.onRoot().performTouchInput {
                swipe(
                    start = androidx.compose.ui.geometry.Offset(center.x, height * 0.85f),
                    end = androidx.compose.ui.geometry.Offset(center.x, height * 0.25f),
                    durationMillis = 400,
                )
            }
            Thread.sleep(700)
            if (hasTextNow("$1,4")) break
        }
        save("pf-home-offline-scrolled.png")
        log("PF offline ethPriceStanding=${hasTextNow("$1,4")}")
        log("PF phase2 DONE")
    }

    @Test
    fun phase3OnlineAgain() {
        unlockIfNeeded()
        Thread.sleep(3_000)
        // Retry banner if present, else pull-to-refresh.
        if (hasTextNow("Retry")) {
            runCatching { clickText("Retry") }
        } else {
            rule.onRoot().performTouchInput { swipeDown() }
        }
        Thread.sleep(12_000)
        expandZero()
        save("pf-home-recovered.png")
        log(
            "PF recovered dollar=${hasTextNow("$")} " +
                "pricesBanner=${hasTextNow("Couldn't update prices")} " +
                "refreshBanner=${hasTextNow("Couldn't refresh")}",
        )
        log("PF phase3 DONE")
    }
}
