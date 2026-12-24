package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/**
 * Noob hunt (15 Dec 2026): first-time-user order, wrong taps,
 * empty states, back paths, every tab and section. Captures
 * + presence logs are the evidence; section() isolates fails.
 */
@OptIn(ExperimentalTestApi::class)
class NoobHuntCaptureTest : Makeover3CaptureBase() {

    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(800)
    }

    private fun tryText(text: String): Boolean =
        runCatching { clickText(text); true }.getOrDefault(false)

    private fun tryTag(tag: String): Boolean =
        runCatching { clickTag(tag); true }.getOrDefault(false)

    @Test
    fun noobTour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("nh-welcome.png")

        section("create-peek") {
            clickText("Create new wallet"); Thread.sleep(1_500)
            save("nh-create-1.png")
            log("NH create extraWord=${hasTextNow("Extra word")}")
            back(); Thread.sleep(1_000)
            save("nh-create-back.png")
        }
        section("import-wrong") {
            if (hasTextNow("Import recovery phrase")) {
                clickText("Import recovery phrase"); Thread.sleep(1_000)
                rule.onNode(hasSetTextAction()).performTextInput("banana banana")
                Thread.sleep(500)
                save("nh-import-wrong.png")
                tryText("Continue"); Thread.sleep(1_000)
                save("nh-import-wrong-continue.png")
                runCatching {
                    rule.onNode(hasSetTextAction()).performTextClearance()
                }
                backKey(); Thread.sleep(1_000)
                save("nh-import-back.png")
            }
        }
        // Fresh start for the real import.
        if (!hasTextNow("Create new wallet")) {
            repeat(3) { if (!hasTextNow("Create new wallet")) back() }
        }
        importWallet()
        log("NH imported")
        Thread.sleep(6_000) // prices/balances settle
        save("nh-home.png")
        log("NH home zero=${hasTextNow("Zero balances")}")

        section("home-expand-price") {
            tryText("Zero balances"); Thread.sleep(2_000)
            save("nh-home-expanded.png")
            scrollUp(); save("nh-home-expanded-scrolled.png")
            // First token row a noob taps.
            val tapped = tryText("Ethereum") || tryText("ETH")
            log("NH tokenRowTapped=$tapped")
            // Reference-chain stats fetch can take a while
            // on the emulator; poll for the price to land.
            var waited = 0
            while (waited < 40_000 && !hasTextNow("$")) {
                Thread.sleep(2_000); waited += 2_000
            }
            log("NH token priceWaitedMs=$waited")
            save("nh-token-detail.png")
            log(
                "NH token priceDollar=${hasTextNow("$")} " +
                    "chart=${hasTextNow("1D") || hasTextNow("24h")}",
            )
            back(); Thread.sleep(1_000)
        }
        section("receive") {
            clickTag("nav-home"); Thread.sleep(1_000)
            val ok = tryTag("home-action-receive") || tryText("Receive")
            log("NH receiveOpened=$ok")
            Thread.sleep(2_500)
            save("nh-receive.png")
            back(); Thread.sleep(1_000)
        }
        section("send-empty") {
            clickTag("nav-send"); Thread.sleep(2_500)
            save("nh-send-gate.png")
            passGate(); Thread.sleep(1_500)
            save("nh-send.png")
            // Noob taps continue with nothing entered.
            tryText("Continue"); Thread.sleep(1_000)
            save("nh-send-empty-continue.png")
            log("NH send stillHere=${hasTextNow("Send")}")
        }
        section("swap") {
            clickTag("nav-swap"); Thread.sleep(3_000)
            save("nh-swap-gate.png")
            passGate(); Thread.sleep(2_500)
            save("nh-swap.png")
            log("NH swap quote=${hasTextNow("Get quote") || hasTextNow("Review")}")
        }
        section("browser-learn") {
            clickTag("nav-browser"); Thread.sleep(3_000)
            save("nh-browser.png")
            scrollUp(); scrollUp()
            save("nh-browser-learn.png")
            log(
                "NH learn articles=${hasTextNow("What Is a Crypto Wallet?")} " +
                    "placeholder=${hasTextNow("Using these links")}",
            )
            tryTag("discover-learn-all"); Thread.sleep(1_000)
            save("nh-browser-learn-all.png")
            scrollUp(); scrollUp()
            val opened = tryTag("discover-learn-seed-phrase-safety") ||
                tryText("Keep Your Seed Phrase Safe")
            log("NH articleOpened=$opened")
            Thread.sleep(1_500)
            save("nh-learn-article.png")
            tryTag("learn-next"); Thread.sleep(1_000)
            save("nh-learn-article-next.png")
            back(); Thread.sleep(1_000)
            save("nh-browser-after-article.png")
        }
        section("browser-search-empty") {
            clickTag("nav-browser"); Thread.sleep(1_500)
            tryTag("discover-search")
            runCatching {
                rule.onNode(hasSetTextAction()).performTextInput("zzzznope")
            }
            Thread.sleep(1_500)
            save("nh-browser-search-empty.png")
            log("NH searchEmpty=${hasTextNow("No apps match")}")
            tryText("Clear search"); Thread.sleep(1_000)
        }
        section("more") {
            clickTag("nav-more"); Thread.sleep(2_000)
            save("nh-more.png")
            scrollUp(); save("nh-more-scrolled.png")
        }
        section("activity") {
            clickTag("nav-home"); Thread.sleep(1_000)
            openActivity()
            save("nh-activity.png")
            back(); Thread.sleep(1_000)
        }
        section("settings") {
            openSettingsHub()
            save("nh-settings.png")
            scrollUp(); save("nh-settings-scrolled.png")
            scrollUp(); save("nh-settings-scrolled2.png")
        }
        section("nav-icons-final") {
            listOf(
                "nav-home" to "home", "nav-send" to "send",
                "nav-swap" to "swap", "nav-browser" to "browser",
                "nav-more" to "more",
            ).forEach { (tag, name) ->
                clickTag(tag); Thread.sleep(2_000)
                save("ni-$name.png")
            }
        }
        log("NH DONE")
    }
}
