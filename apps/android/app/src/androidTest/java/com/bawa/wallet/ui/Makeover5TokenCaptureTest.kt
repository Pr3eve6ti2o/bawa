package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** Makeover V: token page + accounts after group-card fix. */
@OptIn(ExperimentalTestApi::class)
class Makeover5TokenCaptureTest : Makeover3CaptureBase() {

    @Test
    fun tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        section("token") {
            clickTag("nav-home"); Thread.sleep(3_000)
            rule.onNodeWithContentDescription("Search").performClick()
            Thread.sleep(1_500)
            rule.onNode(hasSetTextAction()).performTextInput("XRP")
            Thread.sleep(2_000)
            save("token-search.png")
            rule.onAllNodesWithText("XRP")[0].performClick()
            Thread.sleep(3_000)
            save("token-xrp.png")
        }
        section("accounts") {
            backKey(); Thread.sleep(1_000)
            clickTag("nav-more"); Thread.sleep(1_000)
            clickTag("more-accounts"); Thread.sleep(2_000)
            save("token-accounts.png")
        }
        section("dapps") {
            back(); Thread.sleep(1_000)
            clickTag("nav-browser"); Thread.sleep(3_000)
            save("token-dapps.png")
        }
        log("TOKEN DONE")
    }
}
