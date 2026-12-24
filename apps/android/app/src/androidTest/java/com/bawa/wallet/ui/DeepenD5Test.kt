package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/** DEEPENING D5: browser/learn/DApp/NFT gallery+spam. */
@OptIn(ExperimentalTestApi::class)
class DeepenD5Test : RtBase() {
    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("d5-browser") {
            tapBottomNav(rule, "Browser"); Thread.sleep(4_000); ensureUnlocked()
            saveRootCapture(rule, "d5-browser.png"); dump("d5-browser")
            check(allTexts().isNotEmpty(), "browser empty")
            "browser texts=${allTexts().take(25)}"
        }
        leg("d5-browser-search") {
            val fields = rule.onAllNodes(hasSetTextAction())
            if (fields.fetchSemanticsNodes().isNotEmpty()) {
                runCatching {
                    fields[0].performClick()
                    fields[0].performTextInput("uniswap")
                }
                Thread.sleep(3_000); ensureUnlocked()
                saveRootCapture(rule, "d5-browser-search.png")
                dump("d5-browser-search")
            }
            "search texts=${allTexts().take(25)}"
        }
        back(); Thread.sleep(1_000); ensureUnlocked()
        leg("d5-nfts") {
            tapBottomNav(rule, "Home"); Thread.sleep(2_000); ensureUnlocked()
            if (has("NFTs")) {
                tapText("NFTs"); Thread.sleep(9_000); ensureUnlocked()
            }
            saveRootCapture(rule, "d5-nfts.png"); dump("d5-nfts")
            val spamVisible = allTexts().any {
                it.contains("ethrew", ignoreCase = true)
            }
            "nfts spamVisible=$spamVisible texts=${allTexts().take(30)}"
        }
        leg("d5-learn") {
            tapBottomNav(rule, "Browser"); Thread.sleep(3_000); ensureUnlocked()
            val learn = listOf("News", "Articles", "Guides")
                .firstOrNull { has(it) }
            if (learn != null) {
                runCatching { tapText(learn) }
                Thread.sleep(6_000); ensureUnlocked()
            }
            saveRootCapture(rule, "d5-learn.png"); dump("d5-learn")
            "learn texts=${allTexts().take(25)}"
        }
        finish("d5")
    }
}
