package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/**
 * Nav-icons (15 Dec 2026): each bottom-nav tab selected,
 * light then dark — the icon must read identical in both
 * states; only pill + label emphasis mark selection.
 */
@OptIn(ExperimentalTestApi::class)
class NavIconsCaptureTest : Makeover3CaptureBase() {

    private fun tourTabs(suffix: String) {
        listOf(
            "nav-home" to "home",
            "nav-send" to "send",
            "nav-swap" to "swap",
            "nav-browser" to "browser",
            "nav-more" to "more",
        ).forEach { (tag, name) ->
            section("$name$suffix") {
                clickTag(tag); Thread.sleep(2_500)
                save("ni-$name$suffix.png")
            }
        }
    }

    @Test
    fun navIconsTour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        importWallet()
        log("NI imported")
        tourTabs("")
        section("dark") {
            clickTag("nav-more"); Thread.sleep(1_500)
            clickTag("more-settings"); Thread.sleep(1_500)
            runCatching { clickTag("settings-hub-appearance") }
            if (!hasTextNow("Dark")) clickText("Appearance")
            Thread.sleep(1_000)
            clickText("Dark"); back()
            Thread.sleep(1_000)
        }
        tourTabs("-dark")
        log("NI DONE")
    }
}
