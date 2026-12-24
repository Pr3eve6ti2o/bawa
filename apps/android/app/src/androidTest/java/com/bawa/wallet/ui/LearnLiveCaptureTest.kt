package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/**
 * Learn live device proof (15 Dec 2026): Browser tab live
 * headlines, Search screen + query, reader. Public test
 * mnemonic only.
 */
@OptIn(ExperimentalTestApi::class)
class LearnLiveCaptureTest : Makeover3CaptureBase() {

    @Test
    fun learnLiveFlow() {
        if (hasTextNow("Create new wallet")) {
            importWallet()
        } else {
            unlockIfNeeded()
        }
        Thread.sleep(4_000)
        clickText("Browser")
        Thread.sleep(6_000) // feeds fetch
        save("learn-browser-top.png")
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(1_000)
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(2_000)
        save("learn-browser-live.png")
        log(
            "LL block learn=${hasTextNow("News")} " +
                "search=${hasTextNow("Search")} updated=${hasTextNow("Updated")}",
        )
        val searchTapped = runCatching { clickTag("learn-search-btn"); true }
            .getOrDefault(false)
        Thread.sleep(3_000)
        save("learn-screen.png")
        log("LL screen tapped=$searchTapped guides=${hasTextNow("Guides")}")
        val typed = runCatching {
            rule.onNodeWithTag("learn-search-field")
                .performTextInput("bitcoin")
            true
        }.getOrDefault(false)
        Thread.sleep(2_000)
        save("learn-search-bitcoin.png")
        log("LL search typed=$typed bitcoin=${hasTextNow("Bitcoin")}")
        log("LL DONE")
    }
}
