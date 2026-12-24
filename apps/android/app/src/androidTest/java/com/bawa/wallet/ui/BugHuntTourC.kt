package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/** Bug hunt tour C: Settings hub, every row + sub-screens. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourC : Makeover3CaptureBase() {
    private fun scrollUp() {
        rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(700)
    }

    private fun openSettings() {
        clickTag("nav-more"); Thread.sleep(1_200)
        clickTag("more-settings"); Thread.sleep(1_500)
    }

    private fun tap(name: String, block: () -> Unit) {
        section("bh-$name") {
            block()
            Thread.sleep(1_800)
            save("bh-$name.png")
            log("BH $name landed")
        }
    }

    @Test
    fun tourC() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        openSettings()
        save("bh-settings-hub.png")
        scrollUp(); save("bh-settings-hub-scrolled.png")

        // Current IA: accounts/approvals/contacts live in
        // More only, browser is the Browser tab; only
        // security/networks/advanced are hub rows.
        val rows = listOf(
            "settings-accounts" to "more-accounts",
            "settings-approvals" to "more-approvals",
            "settings-browser" to "nav-browser",
            "settings-contacts" to "more-contacts",
            "settings-security" to "settings-hub-security",
            "settings-networks" to "settings-hub-networks",
            "settings-advanced" to "settings-hub-advanced",
        )
        for ((name, tag) in rows) {
            tap(name) { openRow(tag) }
            scrollUp(); save("bh-$name-scrolled.png")
        }
        // Appearance / dark (Makeover VI loop1 dark section failed here)
        openSettings()
        tap("settings-appearance") { clickText("Appearance") }
        tap("settings-dark") { clickText("Dark") }
        clickTag("nav-home"); Thread.sleep(2_000)
        save("bh-home-dark.png")
        clickTag("nav-browser"); Thread.sleep(2_000)
        save("bh-browser-dark.png")
        log("BH TOUR C DONE")
    }
}
