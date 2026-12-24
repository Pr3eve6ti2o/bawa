package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import org.junit.Test

/** Bug hunt tour H: accounts, contacts, WC, scan entry. */
@OptIn(ExperimentalTestApi::class)
class BugHuntTourH : Makeover3CaptureBase() {
    @Test
    fun tourH() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        section("bh-accounts") {
            // Accounts/Contacts live in More only (VA-31).
            openSettingsHub()
            Thread.sleep(800); save("bh-settings-hub-fixed.png")
            openMoreRow("more-accounts"); Thread.sleep(1_500); save("bh-accounts.png")
        }
        section("bh-contacts") {
            openMoreRow("more-contacts"); Thread.sleep(1_500); save("bh-contacts.png")
        }
        log("BH TOUR H DONE")
    }
}
