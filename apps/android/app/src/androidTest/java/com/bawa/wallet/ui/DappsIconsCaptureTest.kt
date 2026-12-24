package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** DApps website icons: Browser before/after + neighbours. */
@OptIn(ExperimentalTestApi::class)
class DappsIconsCaptureTest : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(1_200)
    }

    @Test
    fun dappsIconsTour() {
        val prefix = System.getProperty("dappsPrefix") ?: "di"
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        importWallet()
        log("DI imported prefix=$prefix")

        section("browser") {
            clickTag("nav-browser"); Thread.sleep(6_000)
            save("$prefix-browser.png")
            clickTag("discover-see-all"); Thread.sleep(6_000)
            save("$prefix-browser-all1.png")
            for ((i, id) in listOf("pancake", "morpho", "safe", "revoke").withIndex()) {
                runCatching {
                    rule.onNodeWithTag("discover-row-$id").performScrollTo()
                }
                Thread.sleep(4_000)
                save("$prefix-browser-all${i + 2}.png")
            }
        }
        section("detail") {
            clickTag("nav-browser"); Thread.sleep(2_000)
            runCatching { clickTag("discover-row-uniswap") }
            Thread.sleep(3_000)
            save("$prefix-detail.png")
            backKey()
        }
        section("neighbours") {
            clickTag("nav-home"); Thread.sleep(2_500)
            save("$prefix-home.png")
            clickTag("nav-more"); Thread.sleep(2_000)
            save("$prefix-more.png")
        }
        log("DI DONE")
    }
}
