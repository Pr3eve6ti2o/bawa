package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/**
 * MAKEOVER IV STEP 4 deepening drive.
 * tour: welcome/import (changed), import public test
 * mnemonic, key sections light then dark, walkthrough
 * legs (send filled, swap amount, approvals, add token,
 * accounts, contacts,
 * search, collectibles, activity, security, hub).
 * Semantics dump: clickables + labelled nodes per key
 * screen (TalkBack order proxy, limits in fragment).
 * Public test mnemonic only; never real funds/keys.
 * Phrase never captured.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4Step4CaptureTest : Makeover3CaptureBase() {

    private fun semanticsDump(label: String) {
        val nodes = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val labelled = nodes.count { n ->
            n.config.toString().contains("Text") ||
                n.config.toString().contains("ContentDescription")
        }
        log("STEP4 semantics $label clickables=${nodes.size} labelled~=$labelled")
        nodes.take(12).forEachIndexed { i, n ->
            log("STEP4 order $label[$i] bounds=${n.boundsInRoot} cfg=${n.config.toString().take(120)}")
        }
    }

    private fun keyTour(suffix: String) {
        unlockIfNeeded()
        section("home$suffix") {
            clickText("Portfolio"); Thread.sleep(4_000)
            save("step4-home$suffix.png"); semanticsDump("home$suffix")
            log("STEP4 home refreshFailed=${hasTextNow("Couldn't refresh")} chip=${hasTextNow("Approval check unfinished — tap to review")}")
        }
        section("send$suffix") {
            clickText("Send"); passGate(); Thread.sleep(1_500)
            save("step4-send$suffix.png"); semanticsDump("send$suffix")
            // First-send walkthrough: recipient + amount.
            runCatching {
                rule.onNode(hasSetTextAction())
                    .performTextInput("0x000000000000000000000000000000000000dEaD")
                clickText("1"); clickText("0")
                Thread.sleep(1_500)
                save("step4-send-filled$suffix.png")
                log("STEP4 send-filled review=${hasTextNow("Review")}")
            }
            clickText("Portfolio")
        }
        section("swap$suffix") {
            clickText("Swap"); passGate(); Thread.sleep(1_500)
            save("step4-swap$suffix.png")
            log("STEP4 swap priceMove=${hasTextNow("Slippage")} tolerance=${hasTextNow("Tolerance")}")
            runCatching {
                clickText("1"); Thread.sleep(3_000)
                save("step4-swap-filled$suffix.png")
            }
            clickText("Portfolio")
        }
        section("receive$suffix") {
            clickText("Receive"); Thread.sleep(2_500)
            save("step4-receive$suffix.png"); semanticsDump("receive$suffix")
            clickText("Portfolio")
        }
        section("collectibles$suffix") {
            clickText("Collectibles"); Thread.sleep(3_000)
            save("step4-collectibles$suffix.png")
            clickText("Assets")
        }
        section("search$suffix") {
            clickTag("global-search-entry"); Thread.sleep(2_000)
            save("step4-search$suffix.png")
            runCatching {
                rule.onNodeWithTag("global-search-field").performTextInput("Eth")
                Thread.sleep(3_000)
                save("step4-search-typed$suffix.png")
            }
            backKey()
        }
        section("activity$suffix") {
            openActivity(); save("step4-activity$suffix.png"); back()
        }
        section("settings$suffix") {
            openSettingsHub(); Thread.sleep(1_500)
            save("step4-settings-hub$suffix.png"); semanticsDump("hub$suffix")
        }
        section("approvals$suffix") {
            openMoreRow("more-approvals"); Thread.sleep(4_000)
            save("step4-approvals$suffix.png")
            log("STEP4 approvals revoke=${hasTextNow("Revoke")} rescan=${hasTextNow("Rescan")}")
            back()
        }
        section("accounts$suffix") {
            openMoreRow("more-accounts"); Thread.sleep(2_500)
            save("step4-accounts$suffix.png"); back()
        }
        section("security$suffix") {
            openSettingsHub()
            clickTag("settings-hub-security"); Thread.sleep(1_500)
            save("step4-security$suffix.png"); semanticsDump("security$suffix")
            back(); clickText("Portfolio")
        }
        section("addtoken$suffix") {
            clickText("Portfolio")
            runCatching {
                clickTag("home-add-token"); Thread.sleep(2_000)
                save("step4-addtoken$suffix.png"); back()
            }
        }
    }

    @Test
    fun step4Tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("step4-welcome.png"); semanticsDump("welcome")
        section("import") {
            clickText("Import recovery phrase"); Thread.sleep(1_500)
            save("step4-import-empty.png")
            log(
                "STEP4 import label=${hasTextNow("Recovery phrase")} " +
                    "dup=${hasTextNow("12 or 24 to continue")} " +
                    "warning=${hasTextNow("Anyone with these words")}",
            )
            back()
        }
        importWallet()
        log("STEP4 imported")
        keyTour("")
        section("dark") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark"); back()
            save("step4-settings-hub-dark-pre.png")
        }
        keyTour("-dark")
        section("lock-unlock") {
            openSettingsHub()
            clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            save("step4-unlock-dark.png")
            unlockIfNeeded()
            save("step4-home-after-unlock-dark.png")
        }
        log("STEP4 DONE tour")
    }
}
