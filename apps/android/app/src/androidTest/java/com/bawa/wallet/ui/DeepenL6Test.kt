package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** DEEPENING loop 6: NFT detail, custom network invalid,
 *  activity export entry. */
@OptIn(ExperimentalTestApi::class)
class DeepenL6Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("l6-nft-detail") {
            tapBottomNav(rule, "Home"); Thread.sleep(2_500); ensureUnlocked()
            if (has("NFTs")) {
                tapText("NFTs"); Thread.sleep(8_000); ensureUnlocked()
            }
            saveRootCapture(rule, "l6-nfts.png"); dump("l6-nfts")
            val condor = allTexts().firstOrNull { it.contains("Condor") }
            if (condor != null) {
                runCatching { tapText(condor) }
                Thread.sleep(4_000); ensureUnlocked()
                saveRootCapture(rule, "l6-nft-detail.png")
                dump("l6-nft-detail")
            }
            "nft texts=${allTexts().take(25)}"
        }
        leg("l6-custom-network-invalid") {
            tapBottomNav(rule, "More"); Thread.sleep(2_500); ensureUnlocked()
            tapText("Settings"); Thread.sleep(3_000); ensureUnlocked()
            if (has("Networks")) {
                tapText("Networks"); Thread.sleep(3_500); ensureUnlocked()
            }
            for (i in 0..6) {
                if (has("Chain ID")) break
                swipeUp(); Thread.sleep(600)
            }
            val fields = rule.onAllNodes(hasSetTextAction())
            val n = fields.fetchSemanticsNodes().size
            RtLog.line("l6 network fields=$n texts=${allTexts().take(15)}")
            saveRootCapture(rule, "l6-network-form.png")
            dump("l6-network-form")
            "fields=$n texts=${allTexts().take(25)}"
        }
        finish("l6")
    }
}
