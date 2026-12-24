package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** Makeover V B5 owl/watch/onboarding + B34 loop 2. */
@OptIn(ExperimentalTestApi::class)
class Makeover5B5CaptureTest : Makeover3CaptureBase() {

    @Test
    fun tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_500)
        save("b5-loop14-welcome.png")

        section("watch") {
            clickTag("welcome-watch"); Thread.sleep(1_500)
            save("b5-loop14-watch.png")
            backKey(); Thread.sleep(1_000)
        }
        section("create-password") {
            clickText("Create new wallet")
            rule.waitUntil(10_000) {
                rule.onAllNodes(hasTestTag("backup-intro"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(1_000)
            save("b5-loop14-backup-intro.png")
            clickTag("backup-intro-defer")
            rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
            Thread.sleep(1_000)
            save("b5-loop14-create-password.png")
            val inputs = rule.onAllNodes(hasSetTextAction())
            val n = inputs.fetchSemanticsNodes().size
            inputs[n - 2].performTextInput(password)
            inputs[n - 1].performTextInput(password)
            rule.onNodeWithText("Create wallet").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
            Thread.sleep(1_000)
            save("b5-loop14-ready.png")
            rule.onNodeWithTag("ready-skip").performClick()
            Thread.sleep(4_000)
            save("b5-loop14-home.png")
        }
        section("receive-op") {
            clickTag("home-action-receive"); Thread.sleep(2_500)
            rule.onNodeWithTag("receive-asset-selector-row").performClick(); Thread.sleep(1_500)
            log("selector sheet=" + rule.onAllNodes(hasTestTag("receive-selector-sheet")).fetchSemanticsNodes().size +
                " usdc=" + rule.onAllNodesWithText("USDC", substring = true).fetchSemanticsNodes().size)
            save("b5-loop14-receive-selector.png")
            rule.onNodeWithTag("receive-asset-evm-10-native").performClick()
            Thread.sleep(1_000)
            Thread.sleep(2_500)
            save("b5-loop14-receive-op.png")
        }
        section("send-swap-loop2") {
            clickTag("nav-send"); Thread.sleep(2_000)
            passGate()
            save("b5-loop14-send.png")
            clickTag("nav-swap"); Thread.sleep(2_500)
            passGate()
            save("b5-loop14-swap.png")
        }
        section("settings-owl") {
            clickTag("nav-more"); Thread.sleep(1_000)
            save("b5-loop14-more.png")
            clickTag("more-settings"); Thread.sleep(1_500)
            save("b5-loop14-settings.png")
        }
        log("B5 DONE")
    }
}
