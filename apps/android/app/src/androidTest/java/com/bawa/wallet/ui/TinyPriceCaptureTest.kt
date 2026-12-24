package com.bawa.wallet.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import org.junit.Assert.assertTrue
import org.junit.Test

/** TINYPRICE (16 Dec 2026): subscript zero-count notation
 * proof on device — PEPE home row + detail hero show
 * $0.0₅… while accessibility speaks the full plain figure. */
@OptIn(ExperimentalTestApi::class)
class TinyPriceCaptureTest : RtBase() {

    private fun allDescriptions(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.let { out += it }
            n.children.forEach(::walk)
        }
        runCatching { walk(rule.onRoot().fetchSemanticsNode()) }
        return out
    }

    @Test
    fun tinyPriceSubscript() {
        RtLog.reset()
        leg("tiny-import") {
            rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
            rule.onNodeWithText("Import recovery phrase").performClick()
            rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
            rule.onNode(hasSetTextAction())
                .performTextInput(List(23) { "abandon" }.joinToString(" ") + " art")
            rule.onNodeWithText("Continue").performClick()
            rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
            val f = rule.onAllNodes(hasSetTextAction())
            f[0].performTextInput("test-password-1")
            f[1].performTextInput("test-password-1")
            rule.onNodeWithText("Create wallet").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
            rule.onNodeWithTag("ready-skip").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
            Thread.sleep(6_000); rule.waitForIdle()
            "imported"
        }
        leg("tiny-add-pepe") {
            addTokenBase(null, "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "tpepe")
            Thread.sleep(8_000); rule.waitForIdle(); ensureUnlocked()
            // PEPE sorts below the fold at zero balance: scroll
            // the home list directly to its row.
            runCatching {
                rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())
                    .fetchSemanticsNodes().indices.forEach { i ->
                        runCatching {
                            rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[i]
                                .performScrollToNode(hasText("PEPE"))
                        }
                    }
            }
            Thread.sleep(1_500); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "tp-home.png"); dump("tp-home")
            val texts = allTexts()
            check(
                texts.any { it.contains("0.0₅") },
                "no subscript price on home: " + texts.take(40),
            )
            check(
                allDescriptions().any { it.contains("0.00000") },
                "spoken full price missing: " + allDescriptions().take(20),
            )
            "home subscript + spoken present"
        }
        leg("tiny-pepe-detail") {
            check(openHomeToken("PEPE"), "PEPE row not found")
            Thread.sleep(8_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "tp-pepe-detail.png"); dump("tp-detail")
            check(allTexts().any { it.contains("0.0₅") }, "no subscript hero")
            check(
                allDescriptions().any { it.contains("0.00000") },
                "spoken hero missing",
            )
            "detail subscript + spoken present"
        }
        RtLog.line("TINY DONE failures=$failures")
        assertTrue("failures=$failures", failures.isEmpty())
    }
}
