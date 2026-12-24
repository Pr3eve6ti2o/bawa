package com.bawa.wallet.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import org.junit.Test

/** DEEPENING D6: accessibility audit — touch targets,
 *  unlabeled clickables, spoken tiny price presence. */
@OptIn(ExperimentalTestApi::class)
class DeepenD6Test : RtBase() {
    private fun audit(label: String): String {
        val root = rule.onRoot(useUnmergedTree = true)
            .fetchSemanticsNode()
        var clickables = 0
        var small = 0
        var unlabeled = 0
        val smallDesc = mutableListOf<String>()
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
            val cfg = node.config
            val clickable = cfg.getOrNull(SemanticsActions.OnClick) != null
            if (clickable) {
                clickables++
                val b = node.boundsInRoot
                // 420dpi: 48dp = 126px. Allow 1px rounding.
                if (b.width < 125f || b.height < 125f) {
                    // Keypad/chip rows may be wide-short by design;
                    // count only truly small both-dim targets.
                    if (b.width < 125f && b.height < 125f) {
                        small++
                        val text = cfg.getOrNull(SemanticsProperties.Text)
                            ?.joinToString("") { it.text } ?: ""
                        val cd = cfg.getOrNull(
                            SemanticsProperties.ContentDescription,
                        )?.joinToString() ?: ""
                        smallDesc += "${b.width.toInt()}x${b.height.toInt()}" +
                            " t=$text cd=$cd"
                    }
                }
                val text = cfg.getOrNull(SemanticsProperties.Text)
                    ?.joinToString("") { it.text } ?: ""
                val cd = cfg.getOrNull(
                    SemanticsProperties.ContentDescription,
                )?.joinToString() ?: ""
                // Child text may label it; check subtree quickly.
                fun subtreeText(
                    n: androidx.compose.ui.semantics.SemanticsNode,
                ): Boolean {
                    val t = n.config.getOrNull(SemanticsProperties.Text)
                        ?.any { it.text.isNotBlank() } == true
                    val c = n.config.getOrNull(
                        SemanticsProperties.ContentDescription,
                    )?.any { it.isNotBlank() } == true
                    return t || c || n.children.any { subtreeText(it) }
                }
                if (text.isBlank() && cd.isBlank() && !subtreeText(node)) {
                    unlabeled++
                }
            }
            node.children.forEach { walk(it) }
        }
        walk(root)
        val line = "audit[$label] clickables=$clickables " +
            "smallBoth=$small unlabeled=$unlabeled small=$smallDesc"
        RtLog.line(line)
        return line
    }

    @Test fun tour() {
        Thread.sleep(3_000); ensureUnlocked()
        leg("d6-home") {
            tapBottomNav(rule, "Home"); Thread.sleep(3_000); ensureUnlocked()
            saveRootCapture(rule, "d6-home.png")
            audit("home")
        }
        leg("d6-pepe-spoken") {
            check(openHomeToken("PEPE"), "PEPE row not found")
            Thread.sleep(6_000); ensureUnlocked()
            saveRootCapture(rule, "d6-pepe.png"); dump("d6-pepe")
            val cds = mutableListOf<String>()
            fun collect(n: androidx.compose.ui.semantics.SemanticsNode) {
                n.config.getOrNull(
                    SemanticsProperties.ContentDescription,
                )?.let { cds += it }
                n.children.forEach { collect(it) }
            }
            collect(
                rule.onRoot(useUnmergedTree = true).fetchSemanticsNode(),
            )
            RtLog.line("d6 cds=${cds.take(20)}")
            audit("pepe")
            "cds=$cds"
        }
        back()
        leg("d6-swap") {
            tapBottomNav(rule, "Swap"); Thread.sleep(3_000); ensureUnlocked()
            audit("swap")
        }
        leg("d6-send") {
            tapBottomNav(rule, "Send"); Thread.sleep(3_000); ensureUnlocked()
            audit("send")
        }
        leg("d6-browser") {
            tapBottomNav(rule, "Browser"); Thread.sleep(3_000); ensureUnlocked()
            audit("browser")
        }
        leg("d6-more") {
            tapBottomNav(rule, "More"); Thread.sleep(3_000); ensureUnlocked()
            audit("more")
        }
        finish("d6")
    }
}
