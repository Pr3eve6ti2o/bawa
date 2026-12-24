package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA: the Solana receive page via the Receive list
 * (the last reachable SOL surface after the Home
 * list defeated four scroll attempts and global
 * search crashed on live trending data).
 */
@OptIn(ExperimentalTestApi::class)
class QA19SolReceiveTest {

    @After
    fun assertNoSwallowedFailures() {
        qaAssertNoNavFailures("QA19SolReceiveTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun solReceivePage() {
        qaImport(rule)
        qaSleep(5_000)
        qaTapNav(rule, "Receive")
        qaSleep(2_500)
        var opened = false
        qaRunCatching("QA19SolReceiveTest.kt:31") {
            rule.onAllNodes(hasScrollAction())[0]
                .performScrollToNode(hasText("Solana"))
            qaSleep(1_200)
            qaTapText(rule, "Solana")
            qaSleep(2_500)
            opened = true
            qaSave(rule, "qa-37-sol-receive.png")
        }
        if (!opened) {
            qaRunCatching("QA19SolReceiveTest.kt:41") { qaSave(rule, "qa-37x-sol-receive-not-reached.png") }
        }
    }
}
