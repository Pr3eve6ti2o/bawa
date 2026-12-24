package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import org.junit.Test

/** Bug hunt tour E: onboarding doors + dark theme. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourE : Makeover3CaptureBase() {
    private fun tap(name: String, block: () -> Unit) {
        section("bh-$name") {
            block()
            Thread.sleep(1_800)
            save("bh-$name.png")
            log("BH $name landed")
        }
    }

    @Test
    fun tourE() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("bh-welcome.png")
        tap("welcome-import") { clickText("Import recovery phrase") }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        tap("welcome-watch") { clickText("Watch an address") }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        // Dark via Appearance coordinate tap on Dark card
        clickTag("nav-more"); Thread.sleep(1_200)
        clickTag("more-settings"); Thread.sleep(1_500)
        clickText("Appearance"); Thread.sleep(1_500)
        save("bh-appearance-open.png")
        rule.onRoot().performTouchInput { click(Offset(830f, 390f)) }
        Thread.sleep(1_500)
        save("bh-appearance-dark.png")
        clickTag("nav-home"); Thread.sleep(2_500)
        save("bh-home-dark.png")
        clickTag("nav-browser"); Thread.sleep(2_000)
        save("bh-browser-dark.png")
        clickTag("nav-more"); Thread.sleep(1_500)
        save("bh-more-dark.png")
        log("BH TOUR E DONE")
    }
}
