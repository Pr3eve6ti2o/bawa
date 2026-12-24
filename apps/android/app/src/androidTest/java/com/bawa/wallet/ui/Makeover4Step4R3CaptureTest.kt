package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/**
 * MAKEOVER IV STEP 4 ROUND 3 final capture tour:
 * fourth-critique final states light+dark, tap-every-
 * button (tabs double-tapped, hub rows visited),
 * populated where honest (live public test account;
 * harness fixtures stand in r2 captures, labelled).
 * Public test mnemonic only; phrase never captured.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4Step4R3CaptureTest : Makeover3CaptureBase() {

    private fun keyTour(suffix: String) {
        unlockIfNeeded()
        section("home$suffix") {
            clickText("Portfolio"); Thread.sleep(4_000)
            save("step4r3-home$suffix.png")
            clickText("Portfolio") // double-tap tab
            Thread.sleep(1_000)
            save("step4r3-home-again$suffix.png")
        }
        section("send$suffix") {
            clickText("Send"); passGate(); Thread.sleep(1_500)
            save("step4r3-send$suffix.png")
            runCatching {
                rule.onNode(hasSetTextAction())
                    .performTextInput("0x000000000000000000000000000000000000dEaD")
                clickText("1"); clickText("0")
                Thread.sleep(1_500)
                save("step4r3-send-filled$suffix.png")
                log("R3 send-filled review=${hasTextNow("Review")}")
            }
            clickText("Portfolio")
        }
        section("swap$suffix") {
            clickText("Swap"); passGate(); Thread.sleep(1_500)
            save("step4r3-swap$suffix.png")
            runCatching {
                clickText("1"); Thread.sleep(3_000)
                save("step4r3-swap-filled$suffix.png")
            }
            clickText("Swap") // double-tap tab
            Thread.sleep(800)
            clickText("Portfolio")
        }
        section("receive$suffix") {
            clickText("Receive"); Thread.sleep(2_500)
            save("step4r3-receive$suffix.png")
            clickText("Receive")
            Thread.sleep(800)
            clickText("Portfolio")
        }
        section("collectibles$suffix") {
            clickText("Collectibles"); Thread.sleep(3_000)
            save("step4r3-collectibles$suffix.png")
            clickText("Assets")
        }
        section("search$suffix") {
            clickTag("global-search-entry"); Thread.sleep(2_000)
            save("step4r3-search$suffix.png")
            runCatching {
                rule.onNodeWithTag("global-search-field").performTextInput("Eth")
                Thread.sleep(3_000)
                save("step4r3-search-typed$suffix.png")
                clickText("Ethereum")
                Thread.sleep(3_000)
                save("step4r3-token$suffix.png")
                back()
            }
            backKey()
        }
        section("activity$suffix") {
            openActivity(); save("step4r3-activity$suffix.png"); back()
        }
        section("scan$suffix") {
            clickTag("hero-scan"); Thread.sleep(2_000)
            save("step4r3-scan$suffix.png")
            backKey()
        }
        section("settings$suffix") {
            openSettingsHub(); Thread.sleep(1_500)
            save("step4r3-hub$suffix.png")
            log("R3 hub advanced=${hasTextNow("Advanced")}")
        }
        // Tap every hub row once (tap-every-button leg).
        listOf(
            "accounts", "approvals", "discover",
            "contacts", "security", "appearance", "currency",
            "networks", "advanced",
        ).forEach { row ->
            section("hub-$row$suffix") {
                openSettingsHub()
                clickTag("settings-hub-$row"); Thread.sleep(2_500)
                save("step4r3-$row$suffix.png")
                back()
            }
        }
        section("positions$suffix") {
            clickText("Portfolio"); Thread.sleep(1_500)
            runCatching {
                clickText("Positions"); Thread.sleep(3_000)
                save("step4r3-positions$suffix.png")
                log("R3 positions verdictDup=${hasTextNow("Your positions")}")
                back()
            }
        }
        section("addtoken$suffix") {
            clickText("Portfolio")
            runCatching {
                clickTag("home-add-token"); Thread.sleep(2_000)
                save("step4r3-addtoken$suffix.png"); back()
            }
        }
    }

    @Test
    fun step4r3Tour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("step4r3-welcome.png")
        section("watch") {
            clickTag("welcome-watch"); Thread.sleep(1_500)
            save("step4r3-watch.png"); back()
        }
        section("import") {
            clickText("Import recovery phrase"); Thread.sleep(1_500)
            save("step4r3-import-empty.png"); back()
        }
        importWallet()
        log("R3 imported")
        keyTour("")
        section("dark") {
            openSettingsHub()
            clickTag("settings-hub-appearance")
            clickText("Dark"); back()
            save("step4r3-hub-dark-pre.png")
        }
        keyTour("-dark")
        section("lock-unlock") {
            openSettingsHub()
            clickText("Lock wallet now")
            rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
            save("step4r3-unlock-dark.png")
            unlockIfNeeded()
            save("step4r3-home-after-unlock-dark.png")
        }
        log("R3 DONE tour")
    }
}
