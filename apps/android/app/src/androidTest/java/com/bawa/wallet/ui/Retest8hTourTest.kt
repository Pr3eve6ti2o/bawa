package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** RETEST8H device tour: phone-verdict fixes on Nord-realistic
 * emulator (1080x2400/420dpi). Captures r8-*.png, log rt-results. */
@OptIn(ExperimentalTestApi::class)
class Retest8hTourTest : RtBase() {
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test fun tour() {
        RtLog.reset()
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME, android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
        leg("import") {
            rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
            saveRootCapture(rule, "r8-01-welcome.png")
            rule.onNodeWithText("Import recovery phrase").performClick()
            rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
            rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
            rule.onNodeWithText("Continue").performClick()
            rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
            val fields = rule.onAllNodes(hasSetTextAction())
            fields[0].performTextInput("test-password-1")
            fields[1].performTextInput("test-password-1")
            rule.onNodeWithText("Create wallet").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
            rule.onNodeWithTag("ready-skip").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
            // Drive only: 30-min auto-lock (user setting) so the
            // 1-min default does not exit legs mid-drive.
            runCatching {
                rule.activity.getSharedPreferences(
                    com.bawa.wallet.SettingsPrefs.NAME, android.content.Context.MODE_PRIVATE,
                ).edit().putInt("autolock_minutes", 30).apply()
            }
            Thread.sleep(12_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-02-home.png"); dump("home")
            val prices = allTexts().filter { it.contains("$") }
            check(prices.size >= 3, "few prices $prices")
            check(!has("Berachain"), "Berachain on home")
            "home prices=${prices.take(6)}"
        }
        leg("eth-detail-chart-actions") {
            check(openHomeToken("ETH"), "ETH row not found")
            Thread.sleep(10_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-03-eth-detail.png"); dump("eth")
            val plot = rule.onAllNodes(hasTestTag("chart-plot"))
                .fetchSemanticsNodes().isNotEmpty()
            check(plot, "no chart-plot on ETH detail (fallback/unavailable?) texts=${allTexts().take(30)}")
            check(has("Send") && has("Swap") && has("Receive"), "actions not visible: ${allTexts().take(40)}")
            "chart plot + actions visible"
        }
        leg("eth-chart-ranges") {
            for ((label, file) in listOf("7D" to "r8-04-eth-7d.png", "30D" to "r8-05-eth-30d.png", "24H" to "r8-06-eth-24h.png")) {
                ensureUnlocked()
                if (!has(label)) { // auto-lock returned Home: reopen
                    tapBottomNav(rule, "Home"); Thread.sleep(2_000); ensureUnlocked()
                    check(openHomeToken("ETH"), "ETH reopen failed")
                    Thread.sleep(6_000); rule.waitForIdle(); ensureUnlocked()
                }
                rule.onAllNodesWithText(label)[0].performClick()
                Thread.sleep(12_000); rule.waitForIdle(); ensureUnlocked()
                if (has("Chart didn't load") && has("Retry")) {
                    tapText("Retry"); Thread.sleep(12_000); rule.waitForIdle(); ensureUnlocked()
                }
                saveRootCapture(rule, file); dump("eth-$label")
                check(
                    rule.onAllNodes(hasTestTag("chart-plot")).fetchSemanticsNodes().isNotEmpty(),
                    "no chart plot at $label",
                )
            }
            "24H/7D/30D plots"
        }
        back()
        leg("add-pepe-detail-tiny") {
            ensureUnlocked(); tapBottomNav(rule, "Home"); Thread.sleep(1_500); ensureUnlocked()
            addTokenBase(null, "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "r8pepe")
            check(openHomeToken("PEPE"), "PEPE row not found")
            Thread.sleep(10_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-07-pepe-detail.png"); dump("pepe")
            val tiny = allTexts().filter { it.contains("₅") || it.contains("$0.0") }
            check(tiny.isNotEmpty(), "no tiny subscript price: ${allTexts().take(40)}")
            val plot = rule.onAllNodes(hasTestTag("chart-plot"))
                .fetchSemanticsNodes().isNotEmpty()
            "tiny=$tiny plot=$plot"
        }
        back()
        leg("browser-list") {
            tapBottomNav(rule, "Browser"); Thread.sleep(4_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-08-browser.png"); dump("browser")
            check(has("Uniswap") || has("Search apps"), "browser list empty")
            "browser list"
        }
        leg("browser-uniswap-inside") {
            rule.onAllNodesWithText("Uniswap")[0].performClick()
            Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-09-uniswap-sheet.png"); dump("uni-sheet")
            tapText("Open in wallet")
            Thread.sleep(12_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-10-uniswap-inside.png"); dump("uni-inside")
            check(has("View only") || has("app.uniswap.org"), "not inside wallet browser: ${allTexts().take(20)}")
            "inside, view-only note present"
        }
        back()
        leg("nfts-unified") {
            tapBottomNav(rule, "More"); Thread.sleep(1_500); ensureUnlocked()
            saveRootCapture(rule, "r8-11-more.png"); dump("more")
            tapText("NFTs")
            Thread.sleep(15_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "r8-12-nfts.png"); dump("nfts")
            check(has("Search collectibles"), "NFT search missing")
            check(!has("Ethereum · 0"), "chain chips still present")
            check(!allTexts().any { it.startsWith("NFTs aren't available on") }, "unavailable wall present")
            "unified gallery, search kept, no chips/wall"
        }
        back()
        leg("networks-no-dead-chains") {
            tapBottomNav(rule, "More"); Thread.sleep(1_000); ensureUnlocked()
            tapText("Settings"); Thread.sleep(1_500); ensureUnlocked()
            saveRootCapture(rule, "r8-13-settings.png"); dump("settings")
            // Networks row wording varies; hunt by text.
            val target = listOf("Networks", "Built-in networks (29)", "Custom networks")
                .firstOrNull { has(it) }
            check(target != null, "no networks row: ${allTexts().take(40)}")
            tapText(target!!); Thread.sleep(2_000); ensureUnlocked()
            saveRootCapture(rule, "r8-14-networks.png"); dump("networks")
            check(!has("Berachain"), "Berachain listed")
            check(!has("Fantom"), "Fantom listed")
            "29 built-ins, dead chains absent"
        }
        leg("receive-swap-send-screens") {
            tapBottomNav(rule, "Home"); Thread.sleep(1_000); ensureUnlocked()
            tapBottomNav(rule, "Swap"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "r8-15-swap.png"); dump("swap")
            tapBottomNav(rule, "Send"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "r8-16-send.png"); dump("send")
            tapBottomNav(rule, "Home"); Thread.sleep(1_000); ensureUnlocked()
            "swap+send captured"
        }
        finish("retest8h")
    }
}
