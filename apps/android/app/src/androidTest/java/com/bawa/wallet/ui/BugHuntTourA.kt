package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour A: Home + Browser + More, every visible control. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourA : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    private fun tap(name: String, shot: String, block: () -> Unit) {
        section("bh-$name") {
            block()
            Thread.sleep(1_800)
            save("bh-$shot.png")
            log("BH $name landed")
        }
    }

    @Test
    fun tourA() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        clickTag("nav-home"); Thread.sleep(2_500)
        save("bh-home.png")

        tap("home-eye", "home-eye") { clickTag("hero-visibility-toggle") }
        tap("home-eye-again", "home-eye2") { clickTag("hero-visibility-toggle") }
        tap("home-account-chip", "home-account") { clickTag("account-chip") }
        clickTag("nav-home"); Thread.sleep(1_200)
        tap("home-sort", "home-sort-menu") { clickTag("home-sort") }
        tap("home-sort-name", "home-sort-name") { clickText("Name") }
        tap("home-search", "home-search") { clickTag("global-search-entry") }
        backKey(); Thread.sleep(800)
        tap("home-add-token", "home-add-token") { clickTag("home-add-token") }
        clickTag("nav-home"); Thread.sleep(1_200)
        tap("home-nfts-tab", "home-nfts") { clickText("NFTs") }
        tap("home-tokens-tab", "home-tokens") { clickText("Tokens") }
        tap("home-small-expand", "home-small-expanded") { clickTag("home-small-balances") }
        tap("home-token-row", "home-token-detail") { clickText("ETH") }
        clickTag("nav-home"); Thread.sleep(1_200)
        tap("home-approval-banner", "home-approvals") { clickText("Approval check unfinished — tap to review") }
        clickTag("nav-home"); Thread.sleep(1_200)
        tap("home-deposit", "home-deposit") { clickText("Receive") }
        clickTag("nav-home"); Thread.sleep(1_200)

        clickTag("nav-browser"); Thread.sleep(2_000)
        save("bh-browser.png")
        tap("browser-category-swap", "browser-cat-swap") { clickText("Swap") }
        tap("browser-category-all", "browser-cat-all") { clickText("All") }
        tap("browser-dapp-row", "browser-dapp-detail") { clickText("Uniswap") }
        clickTag("nav-browser"); Thread.sleep(1_200)
        tap("browser-connected", "browser-connected") { clickText("Connected sites") }
        clickTag("nav-browser"); Thread.sleep(1_200)
        scrollUp()
        tap("browser-see-all", "browser-see-all") { clickText("See all 27") }
        clickTag("nav-browser"); Thread.sleep(1_200)
        tap("browser-scan", "browser-scan") { clickTag("discover-scan") }
        clickTag("nav-browser"); Thread.sleep(1_200)

        clickTag("nav-more"); Thread.sleep(1_500)
        save("bh-more.png")
        // Price alerts were removed with the extras
        // (15 Dec 2026): negative pins, not a tap leg.
        section("bh-alerts-removed") {
            rule.onNodeWithTag("more-toggle-alerts-on").assertDoesNotExist()
            rule.onNodeWithTag("more-toggle-alerts-off").assertDoesNotExist()
            rule.onNodeWithTag("more-alerts-on").assertDoesNotExist()
            rule.onNodeWithTag("more-alerts-off").assertDoesNotExist()
            rule.onNodeWithText("Price alerts").assertDoesNotExist()
            save("bh-alerts-removed.png")
            log("BH alerts-removed landed")
        }
        scrollUp()
        tap("more-nfts", "more-nfts") { clickTag("more-nfts") }
        clickTag("nav-more"); Thread.sleep(1_200)
        tap("more-positions", "more-positions") { clickTag("more-positions") }
        clickTag("nav-more"); Thread.sleep(1_200)
        log("BH TOUR A DONE")
    }
}
