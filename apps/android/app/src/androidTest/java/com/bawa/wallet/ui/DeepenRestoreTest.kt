package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import org.junit.Test

/** Restore Account 1 as current after watch-account drive. */
@OptIn(ExperimentalTestApi::class)
class DeepenRestoreTest : RtBase() {
    @Test fun restore() {
        Thread.sleep(3_000); ensureUnlocked()
        dump("restore-start")
        // Navigate to Accounts via More if nav present.
        runCatching { tapBottomNav(rule, "More") }
        Thread.sleep(2_000); ensureUnlocked()
        if (has("Accounts")) {
            runCatching { tapText("Accounts") }
            Thread.sleep(3_000); ensureUnlocked()
        }
        dump("restore-accounts")
        // Tap first Account 1 node.
        val nodes = rule.onAllNodesWithText("Account 1")
        val count = nodes.fetchSemanticsNodes().size
        RtLog.line("restore account1 nodes=$count")
        if (count > 0) {
            runCatching { nodes[count - 1].performClick() }
            Thread.sleep(3_500); ensureUnlocked()
        }
        saveRootCapture(rule, "restore.png"); dump("restore-done")
        RtLog.line("restore texts=${allTexts().take(20)}")
    }
}
