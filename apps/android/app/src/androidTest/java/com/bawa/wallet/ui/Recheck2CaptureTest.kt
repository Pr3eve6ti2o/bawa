package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import org.junit.Test

/**
 * RECHECK2 (15 Dec 2026): zero-trust noob-eye recheck of
 * 0.9.4. Phases driven by adb between runs:
 *  A create corridor + backup Later (fresh install)
 *  A2 backup reminder must NOT repeat after relaunch
 *  B import test mnemonic + full section/button tour
 *  C offline: cached prices + banner, Learn fallback
 *  D online recovery (+ large-font captures via adb)
 * Public test mnemonic only; seed never revealed/captured.
 */
@OptIn(ExperimentalTestApi::class)
class Recheck2CaptureTest : Makeover3CaptureBase() {

    private fun scrollUp() {
        val scrolled = runCatching {
            rule.onAllNodes(hasScrollAction())[0]
                .performTouchInput { swipeUp() }
            true
        }.getOrDefault(false)
        if (!scrolled) rule.onRoot().performTouchInput { swipeUp() }
        Thread.sleep(900)
    }

    private fun tryText(text: String): Boolean =
        runCatching { clickText(text); true }.getOrDefault(false)

    private fun tryTag(tag: String): Boolean =
        runCatching { clickTag(tag); true }.getOrDefault(false)

    private fun hasTag(tag: String): Boolean =
        rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun phaseACreateAndBackupLater() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        save("rc-welcome.png")
        log("RC welcome create=${hasTextNow("Create new wallet")} import=${hasTextNow("Import recovery phrase")}")

        section("watch-peek") {
            clickTag("welcome-watch"); Thread.sleep(1_500)
            save("rc-watch.png")
            back(); Thread.sleep(1_000)
            log("RC watch backToWelcome=${hasTextNow("Create new wallet")}")
        }
        section("import-wrong-extraword") {
            clickText("Import recovery phrase"); Thread.sleep(1_500)
            save("rc-import.png")
            log("RC import extraWord=${hasTextNow("Extra word")}")
            rule.onNode(hasSetTextAction()).performTextInput("banana banana")
            Thread.sleep(500)
            tryText("Continue"); Thread.sleep(1_500)
            save("rc-import-wrong.png")
            log("RC importWrong stillImport=${hasTextNow("Import")}")
            runCatching { rule.onNode(hasSetTextAction()).performTextClearance() }
            backKey(); Thread.sleep(1_000)
            if (!hasTextNow("Create new wallet")) back()
            Thread.sleep(1_000)
        }
        // Create corridor: defer backup, set password.
        clickText("Create new wallet")
        Thread.sleep(1_500)
        save("rc-create-backup-intro.png")
        if (hasTextNow("Remind me later")) clickText("Remind me later")
        rule.waitUntilExactlyOneExists(hasText("Set a password"), 15_000)
        Thread.sleep(1_500)
        save("rc-set-password.png")
        log("RC setPassword extraWord=${hasTextNow("Extra word")}")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput(password)
        inputs[1].performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 30_000)
        save("rc-ready.png")
        clickTag("ready-skip")
        Thread.sleep(6_000)
        save("rc-home-created.png")
        log(
            "RC created home browser=${hasTextNow("Browser")} " +
                "backupCard=${hasTextNow("Back up now")} later=${hasTextNow("Later")} " +
                "zeroHeader=${hasTextNow("Zero balances")} held=${hasTextNow("Held")}",
        )
        section("backup-later") {
            if (hasTextNow("Later")) {
                clickText("Later"); Thread.sleep(2_000)
                save("rc-home-after-later.png")
                log("RC afterLater backupCard=${hasTextNow("Back up now")}")
            } else {
                log("RC afterLater NO_LATER_BUTTON")
            }
        }
        log("RC phaseA DONE")
    }

    @Test
    fun phaseA2BackupNoRepeat() {
        unlockIfNeeded()
        Thread.sleep(4_000)
        save("rc-home-relaunch.png")
        log(
            "RC relaunch backupCard=${hasTextNow("Back up now")} " +
                "later=${hasTextNow("Later")} browser=${hasTextNow("Browser")}",
        )
        // Tab away and back: reminder must not reappear.
        tryTag("nav-browser"); Thread.sleep(2_000)
        tryTag("nav-home"); Thread.sleep(2_000)
        save("rc-home-relaunch2.png")
        log("RC relaunch2 backupCard=${hasTextNow("Back up now")}")
        log("RC phaseA2 DONE")
    }

    @Test
    fun phaseBImportTour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        importWallet()
        log("RC imported")
        Thread.sleep(8_000) // balances + prices settle
        save("rc-home.png")
        log(
            "RC home dollar=${hasTextNow("$")} zeroHeader=${hasTextNow("Zero balances")} " +
                "held=${hasTextNow("Held")} backupCard=${hasTextNow("Back up now")} " +
                "stale=${hasTextNow("Couldn't update prices")}",
        )
        section("home-list-scroll") {
            scrollUp(); save("rc-home-scroll1.png")
            scrollUp(); save("rc-home-scroll2.png")
            scrollUp(); save("rc-home-scroll3.png")
            log("RC homeScroll zeroHeader=${hasTextNow("Zero balances")}")
            repeat(3) {
                rule.onRoot().performTouchInput { swipeDown() }
                Thread.sleep(600)
            }
        }
        section("token-detail") {
            val tapped = tryText("Ethereum")
            var waited = 0
            while (waited < 40_000 && !hasTextNow("$")) {
                Thread.sleep(2_000); waited += 2_000
            }
            save("rc-token-detail.png")
            log("RC token tapped=$tapped waitedMs=$waited dollar=${hasTextNow("$")} chart=${hasTextNow("1D") || hasTextNow("24h")}")
            back(); Thread.sleep(1_000)
        }
        section("receive") {
            clickTag("nav-home"); Thread.sleep(1_000)
            val ok = tryTag("home-action-receive") || tryText("Deposit") || tryText("Receive")
            Thread.sleep(3_000)
            save("rc-receive.png")
            log("RC receive opened=$ok qrTag=${hasTag("receive-qr")}")
            if (hasTag("receive-asset-selector")) {
                clickTag("receive-asset-selector"); Thread.sleep(1_500)
                save("rc-receive-picker.png")
                backKey(); Thread.sleep(1_000)
            }
            back(); Thread.sleep(1_000)
        }
        section("send") {
            clickTag("nav-send"); Thread.sleep(2_500)
            save("rc-send-gate.png")
            passGate(); Thread.sleep(1_500)
            save("rc-send.png")
            tryText("Continue"); Thread.sleep(1_500)
            save("rc-send-empty-continue.png")
            log("RC send emptyContinue stillSend=${hasTextNow("Send")}")
        }
        section("swap") {
            clickTag("nav-swap"); Thread.sleep(2_500)
            passGate(); Thread.sleep(2_500)
            save("rc-swap.png")
            log("RC swap quoteBtn=${hasTextNow("Get quote")} review=${hasTextNow("Review")}")
        }
        section("browser-icons") {
            clickTag("nav-browser"); Thread.sleep(6_000)
            save("rc-browser.png")
            log("RC browser wc=${hasTextNow("WalletConnect")} learn=${hasTextNow("News")}")
            if (hasTag("discover-see-all")) {
                clickTag("discover-see-all"); Thread.sleep(6_000)
                save("rc-browser-all1.png")
                for ((i, id) in listOf("pancake", "morpho", "safe", "revoke").withIndex()) {
                    runCatching { rule.onNodeWithTag("discover-row-$id").performScrollTo() }
                    Thread.sleep(4_000)
                    save("rc-browser-all${i + 2}.png")
                }
                backKey(); Thread.sleep(1_000)
            }
        }
        section("browser-detail-search") {
            clickTag("nav-browser"); Thread.sleep(2_000)
            runCatching { clickTag("discover-row-uniswap") }
            Thread.sleep(3_000)
            save("rc-dapp-detail.png")
            log("RC dappDetail wc=${hasTextNow("WalletConnect")} connect=${hasTextNow("Connect")}")
            backKey(); Thread.sleep(1_000)
            if (hasTag("discover-search")) {
                clickTag("discover-search"); Thread.sleep(1_000)
                runCatching { rule.onNode(hasSetTextAction()).performTextInput("zzzznope") }
                Thread.sleep(1_500)
                save("rc-browser-search-empty.png")
                log("RC dappSearchEmpty=${hasTextNow("No apps match")}")
                tryText("Clear search"); Thread.sleep(1_000)
                backKey(); Thread.sleep(1_000)
            }
        }
        section("learn-live") {
            clickTag("nav-browser"); Thread.sleep(4_000)
            scrollUp(); scrollUp()
            save("rc-learn-block.png")
            log("RC learn updated=${hasTextNow("Updated")} search=${hasTextNow("Search")}")
            val tapped = tryTag("learn-search-btn")
            Thread.sleep(3_000)
            save("rc-learn-screen.png")
            log("RC learnScreen tapped=$tapped guides=${hasTextNow("Guides")}")
            val typed = runCatching {
                rule.onNodeWithTag("learn-search-field").performTextInput("bitcoin")
                true
            }.getOrDefault(false)
            Thread.sleep(2_500)
            save("rc-learn-search-bitcoin.png")
            log("RC learnSearch typed=$typed bitcoin=${hasTextNow("Bitcoin")}")
            // Open first article result if a row is tappable.
            val opened = tryText("Bitcoin")
            Thread.sleep(4_000)
            save("rc-learn-reader.png")
            log("RC learnReader opened=$opened")
            backKey(); Thread.sleep(1_000)
        }
        section("activity") {
            clickTag("nav-home"); Thread.sleep(1_500)
            openActivity()
            save("rc-activity.png")
            back(); Thread.sleep(1_000)
        }
        section("more-settings") {
            clickTag("nav-more"); Thread.sleep(2_000)
            save("rc-more.png")
            scrollUp(); save("rc-more-scrolled.png")
            openSettingsHub()
            save("rc-settings.png")
            scrollUp(); save("rc-settings-scrolled.png")
            log("RC settings wc=${hasTextNow("WalletConnect")}")
        }
        section("nav-light") {
            listOf(
                "nav-home" to "home", "nav-send" to "send",
                "nav-swap" to "swap", "nav-browser" to "browser",
                "nav-more" to "more",
            ).forEach { (tag, name) ->
                clickTag(tag); Thread.sleep(2_500)
                save("rc-nav-$name.png")
            }
        }
        section("nav-dark") {
            clickTag("nav-more"); Thread.sleep(1_500)
            clickTag("more-settings"); Thread.sleep(1_500)
            runCatching { clickTag("settings-hub-appearance") }
            if (!hasTextNow("Dark")) clickText("Appearance")
            Thread.sleep(1_000)
            clickText("Dark"); back(); Thread.sleep(1_000)
            listOf(
                "nav-home" to "home", "nav-send" to "send",
                "nav-swap" to "swap", "nav-browser" to "browser",
                "nav-more" to "more",
            ).forEach { (tag, name) ->
                clickTag(tag); Thread.sleep(2_500)
                save("rc-nav-$name-dark.png")
            }
            // Restore light for later phases.
            clickTag("nav-more"); Thread.sleep(1_500)
            clickTag("more-settings"); Thread.sleep(1_500)
            runCatching { clickTag("settings-hub-appearance") }
            if (!hasTextNow("Light")) clickText("Appearance")
            Thread.sleep(1_000)
            clickText("Light"); back(); Thread.sleep(1_000)
        }
        log("RC phaseB DONE")
    }

    @Test
    fun phaseETargeted() {
        unlockIfNeeded()
        Thread.sleep(4_000)
        section("token-detail-eth") {
            clickTag("nav-home"); Thread.sleep(2_000)
            val rows = rule.onAllNodes(
                androidx.compose.ui.test.hasText("ETH"),
            )
            log("RC ethRows=${rows.fetchSemanticsNodes().size}")
            rows[0].performClick()
            Thread.sleep(3_000)
            var waited = 0
            while (waited < 40_000 && !hasTextNow("1D")) {
                Thread.sleep(2_000); waited += 2_000
            }
            save("rc-token-detail2.png")
            log(
                "RC tokenDetail dollar=${hasTextNow("$")} " +
                    "chart1D=${hasTextNow("1D")} waitedMs=$waited",
            )
            back(); Thread.sleep(1_000)
        }
        section("activity-more") {
            clickTag("nav-more"); Thread.sleep(2_000)
            clickText("Activity"); Thread.sleep(3_000)
            save("rc-activity.png")
            log("RC activity opened=${hasTextNow("Activity")}")
            back(); Thread.sleep(1_000)
        }
        section("dapp-sheet") {
            clickTag("nav-browser"); Thread.sleep(3_000)
            rule.onNodeWithTag("discover-row-uniswap").performClick()
            Thread.sleep(3_000)
            save("rc-dapp-sheet.png")
            log(
                "RC dappSheet openBrowser=${hasTextNow("Open in browser")} " +
                    "wc=${hasTextNow("WalletConnect")}",
            )
            backKey(); Thread.sleep(1_000)
        }
        section("send-filled") {
            clickTag("nav-send"); Thread.sleep(2_000)
            passGate(); Thread.sleep(1_000)
            rule.onNode(hasSetTextAction())
                .performTextInput("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")
            Thread.sleep(2_000)
            save("rc-send-filled.png")
            log("RC sendFilled continue=${hasTextNow("Continue")} review=${hasTextNow("Review")}")
            tryText("Continue"); Thread.sleep(2_000)
            save("rc-send-filled-next.png")
            log("RC sendNext review=${hasTextNow("Review")} amount=${hasTextNow("Amount")}")
            backKey(); Thread.sleep(1_000)
        }
        section("swap-amount") {
            clickTag("nav-swap"); Thread.sleep(2_000)
            passGate(); Thread.sleep(1_000)
            clickText("1"); Thread.sleep(500)
            save("rc-swap-amount.png")
            log(
                "RC swapAmount quote=${hasTextNow("Get quote")} " +
                    "review=${hasTextNow("Review")} insufficient=${hasTextNow("Insufficient")}",
            )
            tryText("Get quote"); Thread.sleep(6_000)
            save("rc-swap-quote.png")
            log("RC swapQuote review=${hasTextNow("Review")}")
        }
        log("RC phaseE DONE")
    }

    @Test
    fun phaseFAdditional() {
        if (hasTextNow("Create new wallet")) {
            importWallet()
        } else {
            unlockIfNeeded()
        }
        Thread.sleep(8_000)
        save("rc-home-unified.png")
        log(
            "RC unified ethRow=${hasTag("unified-row-ETH")} " +
                "usdcRow=${hasTag("unified-row-USDC")} dollar=${hasTextNow("$")}",
        )
        section("unified-detail") {
            if (hasTag("unified-row-ETH")) {
                clickTag("unified-row-ETH"); Thread.sleep(2_500)
                save("rc-unified-eth.png")
                log(
                    "RC unifiedDetail chains=${hasTextNow("chains")} " +
                        "total=${hasTag("unified-detail-total")}",
                )
                back(); Thread.sleep(1_000)
            }
        }
        section("swap-random-quote") {
            clickTag("nav-swap"); Thread.sleep(2_500)
            passGate(); Thread.sleep(1_500)
            // Random numbers: leading zeros, tiny, huge.
            clickText("0"); clickText("0"); clickText("5")
            Thread.sleep(1_000)
            save("rc-swap-random1.png")
            log("RC swapRandom leadingZeros quote=${hasTextNow("Get quote")}")
            repeat(3) {
                rule.onAllNodes(
                    androidx.compose.ui.test.hasContentDescription("Backspace"),
                ).fetchSemanticsNodes().firstOrNull()?.let {
                    rule.onAllNodes(
                        androidx.compose.ui.test.hasContentDescription("Backspace"),
                    )[0].performClick()
                }
                Thread.sleep(300)
            }
            clickText("0")
            runCatching { clickText(".") }
            repeat(6) { clickText("0") }
            clickText("1")
            Thread.sleep(1_000)
            save("rc-swap-tiny.png")
            log("RC swapTiny quote=${hasTextNow("Get quote")}")
            if (hasTag("swap-get-quote-cta")) {
                clickTag("swap-get-quote-cta")
                var waited = 0
                while (waited < 45_000 && !hasTextNow("Confirm swap") &&
                    !hasTextNow("No quote")
                ) {
                    Thread.sleep(2_000); waited += 2_000
                }
                save("rc-swap-quote-result.png")
                log(
                    "RC swapQuote waitedMs=$waited " +
                        "confirm=${hasTextNow("Confirm swap")} " +
                        "noQuote=${hasTextNow("No quote")} " +
                        "review=${hasTextNow("Review")}",
                )
            }
            // Huge number must error honestly, never hang.
            clickTag("nav-home"); Thread.sleep(1_500)
            clickTag("nav-swap"); Thread.sleep(2_000)
            repeat(9) { clickText("9") }
            Thread.sleep(1_000)
            save("rc-swap-huge.png")
            log("RC swapHuge quote=${hasTextNow("Get quote")}")
        }
        section("add-token") {
            clickTag("nav-home"); Thread.sleep(2_000)
            clickTag("home-add-token"); Thread.sleep(2_000)
            save("rc-addtoken.png")
            rule.onNodeWithTag("addtoken-contract")
                .performTextInput("0x1234invalid")
            clickTag("addtoken-fetch"); Thread.sleep(4_000)
            save("rc-addtoken-invalid.png")
            log("RC addTokenInvalid stillHere=${hasTextNow("Add token")}")
            rule.onNodeWithTag("addtoken-contract").performTextClearance()
            rule.onNodeWithTag("addtoken-contract")
                .performTextInput("0x6B175474E89094C44Da98b954EedeAC495271d0F")
            clickTag("addtoken-fetch")
            var waited = 0
            while (waited < 45_000 && !hasTag("addtoken-add")) {
                Thread.sleep(2_000); waited += 2_000
            }
            save("rc-addtoken-preview.png")
            log("RC addTokenPreview waitedMs=$waited dai=${hasTextNow("DAI")}")
            if (hasTag("addtoken-add")) {
                clickTag("addtoken-add"); Thread.sleep(4_000)
                save("rc-home-after-addtoken.png")
                log("RC addTokenDone dai=${hasTextNow("DAI")}")
            }
        }
        section("chain-add-remove") {
            openSettingsHub()
            clickTag("settings-hub-networks"); Thread.sleep(2_500)
            save("rc-networks.png")
            // Invalid RPC first.
            rule.onNodeWithTag("net-name").performTextInput("BogusNet")
            rule.onNodeWithTag("net-chain-id").performTextInput("999991")
            rule.onNodeWithTag("net-rpc")
                .performTextInput("https://invalid.example.invalid")
            rule.onNodeWithTag("net-symbol").performTextInput("BOG")
            clickTag("net-add"); Thread.sleep(6_000)
            save("rc-network-invalid.png")
            log("RC chainInvalid bogus=${hasTextNow("BogusNet added")}")
            // Valid: Base Sepolia 84532.
            rule.onNodeWithTag("net-name").performTextClearance()
            rule.onNodeWithTag("net-name").performTextInput("Base Sepolia RC")
            rule.onNodeWithTag("net-chain-id").performTextClearance()
            rule.onNodeWithTag("net-chain-id").performTextInput("84532")
            rule.onNodeWithTag("net-rpc").performTextClearance()
            rule.onNodeWithTag("net-rpc")
                .performTextInput("https://sepolia.base.org")
            rule.onNodeWithTag("net-symbol").performTextClearance()
            rule.onNodeWithTag("net-symbol").performTextInput("ETH")
            clickTag("net-add")
            var waited = 0
            while (waited < 45_000 && !hasTextNow("added")) {
                Thread.sleep(2_000); waited += 2_000
            }
            save("rc-network-added.png")
            log("RC chainAdded waitedMs=$waited present=${hasTextNow("Base Sepolia RC")}")
            // Remove (two-tap confirm), then re-add.
            if (hasTag("net-remove-84532")) {
                clickTag("net-remove-84532"); Thread.sleep(1_000)
                clickTag("net-remove-84532"); Thread.sleep(3_000)
                save("rc-network-removed.png")
                log("RC chainRemoved msg=${hasTextNow("Network removed")}")
            }
            back(); Thread.sleep(1_000)
        }
        section("browser-inapp") {
            clickTag("nav-browser"); Thread.sleep(3_000)
            rule.onNodeWithTag("discover-row-uniswap").performClick()
            Thread.sleep(2_000)
            save("rc-dapp-sheet2.png")
            log("RC dappSheet openInWallet=${hasTextNow("Open in wallet")}")
            clickTag("discover-open-site")
            Thread.sleep(10_000)
            save("rc-inapp-dapp.png")
            log(
                "RC inAppDapp host=${hasTag("inapp-browser-host")} " +
                    "webview=${hasTag("inapp-browser-webview")} " +
                    "note=${hasTextNow("View only")}",
            )
            back(); Thread.sleep(1_500)
            log("RC inAppBack browser=${hasTextNow("Browser")}")
        }
        section("learn-inapp") {
            clickTag("nav-browser"); Thread.sleep(3_000)
            scrollUp(); scrollUp()
            tryTag("learn-search-btn"); Thread.sleep(3_000)
            // Open first live article, then Read at source.
            val opened = tryText("Bitcoin") || tryText("Ethereum")
            Thread.sleep(3_000)
            save("rc-learn-reader2.png")
            log("RC learnReader2 opened=$opened read=${hasTag("learn-read-source")}")
            if (hasTag("learn-read-source")) {
                clickTag("learn-read-source"); Thread.sleep(10_000)
                save("rc-inapp-learn.png")
                log("RC inAppLearn webview=${hasTag("inapp-browser-webview")}")
                back(); Thread.sleep(1_500)
            }
            backKey(); Thread.sleep(1_000)
        }
        log("RC phaseF DONE")
    }

    @Test
    fun phaseCOffline() {
        unlockIfNeeded()
        Thread.sleep(15_000) // refresh attempts fail offline
        save("rc-home-offline.png")
        log(
            "RC offline dollar=${hasTextNow("$")} " +
                "pricesBanner=${hasTextNow("Couldn't update prices")} " +
                "refreshBanner=${hasTextNow("Couldn't refresh")}",
        )
        scrollUp(); save("rc-home-offline-scroll.png")
        section("learn-offline") {
            clickTag("nav-browser"); Thread.sleep(4_000)
            scrollUp(); scrollUp()
            save("rc-learn-offline.png")
            log("RC learnOffline learn=${hasTextNow("News")}")
            tryTag("learn-search-btn"); Thread.sleep(3_000)
            save("rc-learn-offline-screen.png")
            log("RC learnOffline guides=${hasTextNow("Guides")}")
            backKey(); Thread.sleep(1_000)
        }
        log("RC phaseC DONE")
    }

    @Test
    fun phaseDRecovery() {
        unlockIfNeeded()
        Thread.sleep(3_000)
        if (hasTextNow("Retry")) {
            runCatching { clickText("Retry") }
        } else {
            rule.onRoot().performTouchInput { swipeDown() }
        }
        Thread.sleep(12_000)
        save("rc-home-recovered.png")
        log(
            "RC recovered dollar=${hasTextNow("$")} " +
                "pricesBanner=${hasTextNow("Couldn't update prices")} " +
                "backupCard=${hasTextNow("Back up now")}",
        )
        section("large-font") {
            save("rc-home-largefont.png")
            clickTag("nav-browser"); Thread.sleep(3_000)
            save("rc-browser-largefont.png")
            clickTag("nav-home"); Thread.sleep(1_500)
        }
        log("RC phaseD DONE")
    }

    @Test
    fun phaseGAdditionalBatch() {
        unlockIfNeeded()
        Thread.sleep(20_000)
        // Unified rows: scroll until ETH unified row composes.
        var unified = false
        repeat(20) {
            if (hasTag("unified-row-ETH")) { unified = true; return@repeat }
            runCatching {
                rule.onAllNodes(hasScrollAction())[0]
                    .performTouchInput { swipeUp() }
            }
            Thread.sleep(700)
        }
        save("rc-home-unified-scroll.png")
        log("RC unifiedScroll eth=$unified usdc=${hasTag("unified-row-USDC")}")
        if (unified) {
            clickTag("unified-row-ETH"); Thread.sleep(2_500)
            save("rc-unified-detail.png")
            log(
                "RC unifiedDetail chains=${hasTag("unified-detail-chains")} " +
                    "total=${hasTag("unified-detail-total")}",
            )
            back(); Thread.sleep(1_500)
        }
        tryTag("nav-more"); Thread.sleep(2_500)
        save("rc-more.png")
        // Password switch off then on (wrong password first).
        section("password-switch") {
            tryTag("nav-more"); Thread.sleep(2_000)
            repeat(3) { if (!hasTag("more-password-unlock")) scrollUp() }
            Thread.sleep(800)
            save("rc-more-password.png")
            clickTag("more-password-unlock"); Thread.sleep(1_500)
            save("rc-password-off-dialog.png")
            rule.onNodeWithTag("more-password-field").performTextInput("wrong-pass")
            clickTag("more-password-confirm"); Thread.sleep(2_000)
            log("RC passwordOffWrong error=${hasTag("more-password-error")}")
            rule.onNodeWithTag("more-password-field").performTextClearance()
            rule.onNodeWithTag("more-password-field").performTextInput(password)
            clickTag("more-password-confirm"); Thread.sleep(2_500)
            log("RC passwordOff done dialogGone=${!hasTag("more-password-confirm")}")
            // Turn back on.
            repeat(3) { if (!hasTag("more-password-unlock")) scrollUp() }
            clickTag("more-password-unlock"); Thread.sleep(1_500)
            rule.onNodeWithTag("more-password-field").performTextInput(password)
            clickTag("more-password-confirm"); Thread.sleep(2_500)
            log("RC passwordOn done dialogGone=${!hasTag("more-password-confirm")}")
        }
        log("RC phaseG DONE")
    }

    @Test
    fun phaseHForgotAndWatchNft() {
        // Locked vault expected (adb pm clear + import done outside,
        // or existing locked wallet). Forgot corridor first.
        Thread.sleep(2_500)
        if (hasTag("unlock-forgot")) {
            clickTag("unlock-forgot"); Thread.sleep(2_000)
            save("rc-forgot.png")
            log(
                "RC forgot title=${hasTag("forgot-title")} " +
                    "import=${hasTag("forgot-import")}",
            )
            clickTag("forgot-import"); Thread.sleep(1_500)
            save("rc-forgot-confirm.png")
            log("RC forgotConfirm shown=${hasTag("forgot-import-confirm")}")
            clickTag("forgot-import-cancel"); Thread.sleep(1_000)
            back(); Thread.sleep(1_500) // RETEST10H VA-10 top-bar back
            log("RC forgotBack unlock=${hasTag("unlock-forgot")}")
        } else {
            log("RC forgot SKIP not-locked")
            save("rc-phaseH-state.png")
        }
        log("RC phaseH DONE")
    }

    @Test
    fun phaseIWatchNft() {
        // Fresh app (pm clear outside): watch a public NFT holder.
        Thread.sleep(2_500)
        clickTag("welcome-watch"); Thread.sleep(2_000)
        save("rc-watch-entry.png")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performClick(); Thread.sleep(800)
        inputs[0].performTextInput("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
        Thread.sleep(1_500)
        save("rc-watch-filled.png")
        val added = tryText("Watch this address") || tryText("Watch wallet") ||
            tryText("Add watch") || tryText("Continue")
        Thread.sleep(6_000)
        save("rc-watch-home.png")
        log("RC watchNft added=$added home=${hasTextNow("Tokens")}")
        // NFTs segment on Home.
        if (hasTextNow("NFTs")) {
            clickText("NFTs")
            var waited = 0
            while (waited < 60_000 && !hasTextNow("Ethereum")) {
                Thread.sleep(3_000); waited += 3_000
            }
            Thread.sleep(4_000)
            save("rc-watch-nfts.png")
            log(
                "RC watchNfts waitedMs=$waited ethereum=${hasTextNow("Ethereum")} " +
                    "empty=${hasTextNow("No NFTs")} error=${hasTextNow("Couldn't")}",
            )
            scrollUp(); Thread.sleep(2_000)
            save("rc-watch-nfts2.png")
        }
        log("RC phaseI DONE")
    }
}
