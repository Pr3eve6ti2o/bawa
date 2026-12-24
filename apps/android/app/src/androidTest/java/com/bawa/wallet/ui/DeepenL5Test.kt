package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Test

/** DEEPENING loop 5: chart ranges, NFT detail/hide entry,
 *  learn article open, send ENS shape. */
@OptIn(ExperimentalTestApi::class)
class DeepenL5Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l5-chart-ranges") {
            tapBottomNav(rule, "Home"); Thread.sleep(2_500); ensureUnlocked()
            check(openHomeToken("ETH"), "ETH row not found")
            Thread.sleep(8_000); ensureUnlocked()
            saveRootCapture(rule, "l5-eth-24h.png"); dump("l5-eth-24h")
            if (has("7D")) {
                tapText("7D"); Thread.sleep(8_000); ensureUnlocked()
                saveRootCapture(rule, "l5-eth-7d.png"); dump("l5-eth-7d")
            }
            if (has("30D")) {
                tapText("30D"); Thread.sleep(8_000); ensureUnlocked()
                saveRootCapture(rule, "l5-eth-30d.png"); dump("l5-eth-30d")
            }
            "ranges texts=${allTexts().take(20)}"
        }
        leg("l5-nft-detail") {
            tapBottomNav(rule, "Home"); Thread.sleep(2_500); ensureUnlocked()
            if (has("NFTs")) {
                tapText("NFTs"); Thread.sleep(8_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l5-nfts.png"); dump("l5-nfts")
            val condor = allTexts().firstOrNull {
                it.contains("Condor")
            }
            if (condor != null) {
                runCatching { tapText(condor) }
                Thread.sleep(4_000); ensureUnlocked()
                saveRootCapture(rule, "l5-nft-detail.png")
                dump("l5-nft-detail")
            }
            "nft texts=${allTexts().take(25)}"
        }
        leg("l5-send-ens") {
            tapBottomNav(rule, "Send"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "l5-send.png"); dump("l5-send")
            "send texts=${allTexts().take(20)}"
        }
        finish("l5")
    }
}
