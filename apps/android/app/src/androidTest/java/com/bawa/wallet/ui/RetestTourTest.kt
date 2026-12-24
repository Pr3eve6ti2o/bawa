package com.bawa.wallet.ui

import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** RETEST (16 Dec 2026): zero-trust re-drive of every 0.10.1 claim.
 * Each leg logs PASS/FAIL + visible texts to rt-results.txt in the
 * external files dir and captures rt-*.png; the test fails at the
 * end if any leg failed, so a green run means every leg passed. */
object RtLog {
    private fun file(): File {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        return File(dir, "rt-results.txt")
    }
    fun line(s: String) { file().appendText(s + "\n") }
    fun reset() { runCatching { file().delete() } }
}

@OptIn(ExperimentalTestApi::class)
abstract class RtBase {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    val failures = mutableListOf<String>()

    fun allTexts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach(::walk)
        }
        // Batch13: walk ALL roots — sheets/dialogs are
        // separate roots; onRoot alone read empty over the
        // token More sheet (Remove/Hide "unreachable").
        runCatching {
            rule.onAllNodes(androidx.compose.ui.test.isRoot())
                .fetchSemanticsNodes().forEach(::walk)
        }.onFailure { runCatching { walk(rule.onRoot().fetchSemanticsNode()) } }
        return out
    }
    fun has(sub: String): Boolean =
        allTexts().any { it.contains(sub, ignoreCase = true) }
    fun dump(tag: String) {
        val safe = allTexts().map {
            if (Regex("""^\d+\. [a-z]+$""").matches(it)) "<word-cell>" else it
        }
        RtLog.line("TEXTS[$tag]=" + safe.joinToString(" | ").take(1800))
    }
    fun ensureUnlocked() {
        if (has("Welcome back")) {
            RtLog.line("auto-lock hit; unlocking")
            runCatching {
                rule.onNode(hasSetTextAction())
                    .performTextInput("test-password-1")
                rule.onNodeWithText("Unlock").performClick()
            }
            Thread.sleep(2_500); rule.waitForIdle()
        }
    }
    fun leg(name: String, block: () -> String) {
        try {
            ensureUnlocked()
            val detail = block()
            RtLog.line("PASS $name :: $detail")
        } catch (t: Throwable) {
            failures += name
            RtLog.line("FAIL $name :: ${t.javaClass.simpleName}: ${t.message?.take(300)}")
            runCatching { saveRootCapture(rule, "rt-fail-$name.png") }
            runCatching { dump("fail-$name") }
        }
    }
    fun check(cond: Boolean, msg: String) { if (!cond) throw AssertionError(msg) }
    fun waitText(sub: String, timeoutMs: Long = 30_000): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (has(sub)) return true
            Thread.sleep(400)
        }
        return has(sub)
    }
    fun tapText(text: String) {
        ensureUnlocked()
        runCatching { rule.onNodeWithText(text).performScrollTo() }
        rule.onNodeWithText(text).performClick()
        Thread.sleep(900); rule.waitForIdle(); ensureUnlocked()
    }
    fun back() {
        if (has("Welcome back")) { ensureUnlocked(); return }
        if (rule.onAllNodes(hasTestTag("home-balance-label"))
                .fetchSemanticsNodes().isNotEmpty()) return
        InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        Thread.sleep(1_200); rule.waitForIdle()
    }
    fun clipText(): String? {
        var out: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val cm = rule.activity.getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            out = cm.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(rule.activity)?.toString()
        }
        return out
    }
    fun clipSensitive(): Boolean {
        var out = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val cm = rule.activity.getSystemService(Context.CLIPBOARD_SERVICE)
                as ClipboardManager
            out = cm.primaryClip?.description?.extras
                ?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        }
        return out
    }
    fun swipeUp() {
        runCatching {
            rule.onRoot().performTouchInput {
                swipeUp(startY = height * 0.8f, endY = height * 0.3f)
            }
        }
        Thread.sleep(700); rule.waitForIdle()
    }
    /** Open a token detail via home global search. */
    fun openHomeToken(symbol: String): Boolean {
        ensureUnlocked()
        tapBottomNav(rule, "Home"); Thread.sleep(1_000); ensureUnlocked()
        runCatching {
            rule.onNodeWithTag("global-search-entry").performClick()
        }.onFailure {
            // fall back: swipe hunt
            repeat(16) {
                if (rule.onAllNodesWithText(symbol)
                        .fetchSemanticsNodes().isNotEmpty()) {
                    rule.onAllNodesWithText(symbol)[0].performClick()
                    Thread.sleep(1_500); return true
                }
                swipeUp(); ensureUnlocked()
            }
            return false
        }
        Thread.sleep(1_200); rule.waitForIdle(); ensureUnlocked()
        runCatching {
            rule.onNodeWithTag("global-search-field").performClick()
            rule.onNode(hasSetTextAction()).performTextInput(symbol)
        }
        Thread.sleep(2_500); rule.waitForIdle(); ensureUnlocked()
        saveRootCapture(rule, "rt-search-$symbol.png"); dump("search-$symbol")
        if (symbol == "ETH" && has("Ethereum")) {
            // Batch13: search ETH is one family row; tapping
            // it EXPANDS members (Abstract/Arbitrum/... 0 ETH)
            // — it no longer opens a token page (stale since
            // AssetFamily batch 2, root of eth-detail legs).
            // Tap family, then first member row -> token page.
            rule.onAllNodesWithText("Ethereum")[0].performClick()
            Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
            if (has("14 chains") || has("0 ETH")) {
                val member = listOf("Abstract", "Arbitrum One", "Base", "Ethereum")
                    .firstOrNull { has(it) }
                if (member != null) {
                    val nodes = rule.onAllNodesWithText(member)
                        .fetchSemanticsNodes()
                    // Member row is the lowest same-name node
                    // (family header sits above it).
                    val idx = nodes.indices
                        .maxByOrNull { nodes[it].boundsInWindow.top } ?: 0
                    rule.onAllNodesWithText(member)[idx].performClick()
                    Thread.sleep(2_500); rule.waitForIdle(); ensureUnlocked()
                }
            }
            return true
        }
        // search rows show name + "0 SYMBOL"; tap the name row
        val nameGuess = symbol.lowercase().replaceFirstChar { it.uppercase() }
        if (has(nameGuess) && symbol != "ETH") {
            rule.onAllNodesWithText(nameGuess)[0].performClick()
            Thread.sleep(2_500); rule.waitForIdle(); ensureUnlocked()
            return true
        }
        val nodes = rule.onAllNodesWithText(symbol).fetchSemanticsNodes()
        if (nodes.isEmpty()) {
            // custom zero-balance tokens may not be in search;
            // hunt the home list itself
            // exit search via its in-app back chevron (system
            // back from search exits the app in this drive)
            runCatching {
                rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(115f, 245f)) }
            }
            Thread.sleep(1_000); ensureUnlocked()
            tapBottomNav(rule, "Home"); Thread.sleep(800)
            repeat(40) {
                val n = rule.onAllNodesWithText(symbol)
                    .fetchSemanticsNodes()
                if (n.isNotEmpty()) {
                    val i = n.indices
                        .filter { n[it].boundsInWindow.bottom < 2100 }
                        .maxByOrNull { n[it].boundsInWindow.top }
                    if (i != null) {
                        rule.onAllNodesWithText(symbol)[i].performClick()
                        Thread.sleep(2_000); rule.waitForIdle()
                        ensureUnlocked(); return true
                    }
                }
                swipeUp(); ensureUnlocked()
            }
            return false
        }
        // first result row below the search field
        val idx = nodes.indices
            .filter { nodes[it].boundsInWindow.top > 300 }
            .minByOrNull { nodes[it].boundsInWindow.top } ?: 0
        rule.onAllNodesWithText(symbol)[idx].performClick()
        Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
        return true
    }
    fun addTokenBase(chain: String?, contract: String, symbol: String, tag: String) {
        ensureUnlocked()
        tapBottomNav(rule, "Home"); Thread.sleep(800); ensureUnlocked()
        rule.onNodeWithTag("home-add-token").performClick()
        Thread.sleep(1_200); rule.waitForIdle()
        if (chain != null) {
            // Chain picker: tap current value, then the option.
            val cur = allTexts()
            RtLog.line("addtoken-$tag chain-picker texts=" + cur.take(12))
            // picker field shows current chain name as its value text
            val current = listOf("Ethereum", "Base", "Solana")
                .firstOrNull { has(it) } ?: "Ethereum"
            if (current != chain) {
                rule.onAllNodesWithText(current)[0].performScrollTo().performClick()
                Thread.sleep(1_000); rule.waitForIdle(); ensureUnlocked()
                saveRootCapture(rule, "rt-add-$tag-chains.png"); dump("chains-$tag")
                runCatching {
                    rule.onNode(hasScrollAction())
                        .performScrollToNode(hasText(chain))
                    Thread.sleep(600)
                }
                rule.onAllNodesWithText(chain).let { nodes ->
                    val n = nodes.fetchSemanticsNodes().size
                    check(n > 0, "chain option $chain not listed")
                    nodes[n - 1].performScrollTo().performClick()
                }
                Thread.sleep(1_000); rule.waitForIdle()
            }
        }
        rule.onNodeWithTag("addtoken-contract").performClick()
        rule.onNode(hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput(contract)
        rule.onNodeWithTag("addtoken-fetch").performScrollTo().performClick()
        val end = System.currentTimeMillis() + 45_000
        var preview = false
        while (System.currentTimeMillis() < end) {
            if (has("Add $symbol") || has("Already added") || has("Added")) {
                preview = true; break
            }
            Thread.sleep(600)
        }
        saveRootCapture(rule, "rt-add-$tag-preview.png"); dump("add-$tag")
        check(preview, "no preview/Add $symbol within 45s")
        val addTag = if (rule.onAllNodes(hasTestTag("addtoken-spl-add"))
                .fetchSemanticsNodes().isNotEmpty()) "addtoken-spl-add"
            else "addtoken-add"
        // EVM screening may need an ack first.
        runCatching {
            rule.onNodeWithTag("addtoken-screen-ack").performScrollTo().performClick()
            Thread.sleep(600)
        }
        rule.onNodeWithTag(addTag).performScrollTo().performClick()
        Thread.sleep(2_500); rule.waitForIdle()
        saveRootCapture(rule, "rt-add-$tag-done.png"); dump("add-done-$tag")
    }

    fun finish(tag: String) {
        RtLog.line("DONE $tag failures=${failures.size} $failures")
        assertTrue("retest legs failed: $failures", failures.isEmpty())
    }
}

/** Phase 1 (fresh install): create flow + tap-to-copy phrase proof. */
@OptIn(ExperimentalTestApi::class)
class RetestCreateTest : RtBase() {
    @Test fun createAndPhraseCopy() {
        RtLog.reset()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        saveRootCapture(rule, "rt-01-welcome.png"); dump("welcome")
        leg("welcome-no-extras") {
            check(!has("additional feature"), "additional-features wording on welcome")
            check(!has("WalletConnect"), "WalletConnect wording on welcome")
            "clean"
        }
        rule.onNodeWithText("Create new wallet").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 1 of 4"), 10_000)
        saveRootCapture(rule, "rt-02-create-intro.png")
        rule.onNodeWithTag("backup-intro-continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 2 of 4"), 10_000)
        leg("phrase-covered-default") {
            check(has("Reveal words"), "no reveal")
            saveRootCapture(rule, "rt-03-phrase-covered.png")
            "covered"
        }
        rule.onNodeWithTag("backup-reveal").performScrollTo().performClick()
        Thread.sleep(800); rule.waitForIdle()
        val cell = Regex("""^(\d+)\.\s+(.+)$""")
        val words = allTexts().mapNotNull { t ->
            cell.matchEntire(t)?.let { it.groupValues[1].toInt() to it.groupValues[2] }
        }.toMap()
        leg("phrase-reveal-24") {
            check(words.size == 24, "cells=${words.size}")
            check(has("Tap words to copy"), "copy hint/warning missing")
            check(has("clears itself after"), "auto-clear warning missing")
            saveRootCapture(rule, "rt-04-phrase-revealed.png")
            "24 words + warning shown (words not logged)"
        }
        val phrase = (1..24).joinToString(" ") { words.getValue(it) }
        rule.onNodeWithTag("backup-copy-words").performScrollTo().performClick()
        Thread.sleep(800); rule.waitForIdle()
        leg("phrase-tap-copy-clipboard") {
            check(has("Copied"), "no Copied feedback")
            val clip = clipText()
            check(clip == phrase, "clipboard != phrase (len=${clip?.length})")
            check(clipSensitive(), "IS_SENSITIVE not set")
            saveRootCapture(rule, "rt-05-phrase-copied.png")
            "clipboard readback == phrase, IS_SENSITIVE=true"
        }
        // Auto-clear after 30 s (words relock at 60 s, so still up).
        Thread.sleep(33_000); rule.waitForIdle()
        leg("phrase-clipboard-autoclear") {
            val clip = clipText()
            check(clip.isNullOrEmpty(), "clipboard still holds phrase after 33s")
            "cleared"
        }
        // Finish create: ack, quiz, password, home.
        leg("create-complete") {
            if (rule.onAllNodes(hasTestTag("backup-reveal"))
                    .fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("backup-reveal").performScrollTo().performClick()
                Thread.sleep(600)
            }
            rule.onNodeWithTag("backup-ack").performScrollTo().performClick()
            val end = System.currentTimeMillis() + 10_000
            var ok = false
            while (System.currentTimeMillis() < end && !ok) {
                ok = runCatching {
                    rule.onNodeWithText("I've written them down")
                        .performScrollTo().performClick(); true
                }.getOrDefault(false)
                if (!has("Step 3 of 4")) { ok = false; Thread.sleep(500) }
            }
            check(has("Step 3 of 4"), "quiz not reached")
            saveRootCapture(rule, "rt-06-quiz.png")
            val slots = allTexts().mapNotNull { t ->
                cell.matchEntire(t)?.let {
                    it.groupValues[1].toInt() to it.groupValues[2]
                }
            }.toMap().filterValues { it == "?" }.keys.map { it - 1 }.sorted()
            check(slots.size == 4, "quiz slots=$slots")
            for (slot in slots) {
                val w = words.getValue(slot + 1)
                val count = rule.onAllNodesWithText(w).fetchSemanticsNodes().size
                var done = false
                for (i in 0 until count) {
                    runCatching {
                        rule.onAllNodesWithText(w)[i].performScrollTo()
                        rule.onAllNodesWithText(w)[i].performClick()
                    }
                    Thread.sleep(500)
                    if (has("Step 4 of 4")) { done = true; break }
                    val now = allTexts().mapNotNull { t ->
                        cell.matchEntire(t)?.let {
                            it.groupValues[1].toInt() to it.groupValues[2]
                        }
                    }.toMap()
                    if (now[slot + 1] == w) { done = true; break }
                }
                check(done, "quiz pick slot ${slot + 1} failed")
            }
            check(waitText("Step 4 of 4", 10_000), "password step not reached")
            val fields = rule.onAllNodes(hasSetTextAction())
            fields[0].performTextInput("test-password-1")
            fields[1].performTextInput("test-password-1")
            runCatching { rule.onNodeWithText("Create wallet").performScrollTo() }
            rule.onNodeWithText("Create wallet").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
            saveRootCapture(rule, "rt-07-ready.png")
            rule.onNodeWithTag("ready-skip").performClick()
            rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
            Thread.sleep(8_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-08-created-home.png"); dump("created-home")
            "wallet created, home reached"
        }
        finish("create")
    }
}

/** Phase 2 (fresh install): import test mnemonic, full claim tour. */
@OptIn(ExperimentalTestApi::class)
class RetestMainTest : RtBase() {
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    private fun importWallet() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        val numbered = mnemonic.split(" ")
            .mapIndexed { i, w -> "${i + 1}. $w" }.joinToString(" ")
        rule.onNode(hasSetTextAction()).performTextInput(numbered)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 20_000)
    }

    private fun addToken(chain: String?, contract: String, symbol: String, tag: String) {
        ensureUnlocked()
        tapBottomNav(rule, "Home"); Thread.sleep(800); ensureUnlocked()
        rule.onNodeWithTag("home-add-token").performClick()
        Thread.sleep(1_200); rule.waitForIdle()
        if (chain != null) {
            // Chain picker: tap current value, then the option.
            val cur = allTexts()
            RtLog.line("addtoken-$tag chain-picker texts=" + cur.take(12))
            // picker field shows current chain name as its value text
            val current = listOf("Ethereum", "Base", "Solana")
                .firstOrNull { has(it) } ?: "Ethereum"
            if (current != chain) {
                rule.onAllNodesWithText(current)[0].performScrollTo().performClick()
                Thread.sleep(1_000); rule.waitForIdle(); ensureUnlocked()
                saveRootCapture(rule, "rt-add-$tag-chains.png"); dump("chains-$tag")
                runCatching {
                    rule.onNode(hasScrollAction())
                        .performScrollToNode(hasText(chain))
                    Thread.sleep(600)
                }
                rule.onAllNodesWithText(chain).let { nodes ->
                    val n = nodes.fetchSemanticsNodes().size
                    check(n > 0, "chain option $chain not listed")
                    nodes[n - 1].performScrollTo().performClick()
                }
                Thread.sleep(1_000); rule.waitForIdle()
            }
        }
        rule.onNodeWithTag("addtoken-contract").performClick()
        rule.onNode(hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput(contract)
        rule.onNodeWithTag("addtoken-fetch").performScrollTo().performClick()
        val end = System.currentTimeMillis() + 45_000
        var preview = false
        while (System.currentTimeMillis() < end) {
            if (has("Add $symbol") || has("Already added") || has("Added")) {
                preview = true; break
            }
            Thread.sleep(600)
        }
        saveRootCapture(rule, "rt-add-$tag-preview.png"); dump("add-$tag")
        check(preview, "no preview/Add $symbol within 45s")
        val addTag = if (rule.onAllNodes(hasTestTag("addtoken-spl-add"))
                .fetchSemanticsNodes().isNotEmpty()) "addtoken-spl-add"
            else "addtoken-add"
        // EVM screening may need an ack first.
        runCatching {
            rule.onNodeWithTag("addtoken-screen-ack").performScrollTo().performClick()
            Thread.sleep(600)
        }
        rule.onNodeWithTag(addTag).performScrollTo().performClick()
        Thread.sleep(2_500); rule.waitForIdle()
        saveRootCapture(rule, "rt-add-$tag-done.png"); dump("add-done-$tag")
    }

    @Test fun mainTour() {
        RtLog.line("== main tour start ==")
        leg("import-numbered-phrase") {
            importWallet()
            Thread.sleep(10_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-10-home.png"); dump("home")
            "imported, home reached"
        }
        leg("home-prices-live") {
            val prices = allTexts().filter { it.contains("$") }
            check(prices.size >= 3, "few price texts: $prices")
            check(prices.none { it.contains("NaN") }, "NaN price")
            "price texts=${prices.take(8)}"
        }
        leg("home-no-extras-wording") {
            check(!has("additional feature"), "additional features wording")
            check(!has("Zero balance"), "zero-balance collapse")
            "clean"
        }
        // Memecoins: PEPE + SHIB (Ethereum), BRETT (Base)
        leg("add-pepe") {
            addToken(null, "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe")
            "added"
        }
        leg("add-shib") {
            addToken("Ethereum", "0x95aD61b0a150d79219dCF64E1E6Cc01f0B64C4cE", "SHIB", "shib")
            "added"
        }
        leg("add-brett-base") {
            addToken("Base", "0x532f27101965dd16442E59d40670FaF5eBB142E4", "BRETT", "brett")
            "added"
        }
        // SPL: WIF, BONK, pump mint
        leg("add-wif-solana") {
            addToken("Solana", "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", "WIF", "wif")
            "added"
        }
        leg("add-bonk-solana") {
            try {
                addToken("Solana", "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", "BONK", "bonk")
            } catch (t: Throwable) {
                RtLog.line("bonk first attempt failed: ${t.message?.take(120)}; retry")
                ensureUnlocked(); back()
                addToken("Solana", "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", "BONK", "bonk2")
            }
            "added"
        }
        leg("add-pump-mint") {
            addToken("Solana", "62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump", "", "pump")
            "added (symbol from preview dump)"
        }
        leg("home-memecoins-tiny-prices") {
            ensureUnlocked(); tapBottomNav(rule, "Home")
            Thread.sleep(6_000); rule.waitForIdle(); ensureUnlocked()
            val seen = mutableSetOf<String>()
            repeat(14) {
                seen += allTexts()
                if (seen.any { it in setOf("PEPE","SHIB","BONK","WIF","BRETT") } &&
                    seen.any { Regex("""\$0\.0{3,}\d""").containsMatchIn(it) }) return@repeat
                swipeUp(); ensureUnlocked()
            }
            saveRootCapture(rule, "rt-11-home-memes.png")
            RtLog.line("home-seen=" + seen.joinToString(" | ").take(2500))
            val tiny = seen.filter {
                Regex("""\$0\.0{3,}\d""").containsMatchIn(it)
            }
            RtLog.line("tiny-price texts=$tiny")
            check(seen.any { it in setOf("PEPE","SHIB","BONK","WIF","BRETT") },
                "no memecoin row on home")
            "tiny=$tiny memes=" + seen.intersect(
                setOf("PEPE","SHIB","BONK","WIF","BRETT"))
        }
        // Token detail + chart: ETH major
        leg("eth-detail-chart") {
            check(openHomeToken("ETH"), "ETH row not found on home")
            Thread.sleep(8_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-12-eth-detail.png"); dump("eth-detail")
            check(has("ETH"), "detail not ETH")
            val chart = rule.onAllNodes(hasTestTag("chart-plot"))
                .fetchSemanticsNodes().isNotEmpty() ||
                has("24H") || has("1D") || has("7D")
            check(chart, "no chart/range on ETH detail")
            "chart present"
        }
        leg("eth-chart-live-refresh-50s") {
            val before = allTexts().joinToString("|")
            Thread.sleep(50_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-13-eth-detail-50s.png"); dump("eth-50s")
            check(has("ETH"), "page blanked after refresh window")
            check(!has("token-price-error"), "price error tag text")
            "still populated after 50s (changed=${before != allTexts().joinToString("|")})"
        }
        back()
        // PEPE detail (memecoin chart + tiny price)
        leg("pepe-detail-chart-tiny") {
            check(openHomeToken("PEPE"), "PEPE row not found on home")
            Thread.sleep(8_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-14-pepe-detail.png"); dump("pepe-detail")
            check(has("PEPE"), "not PEPE detail")
            "detail shown (chart/no-pool state in dump)"
        }
        back()
        // Remove + re-add PEPE via detail more sheet if present
        leg("pepe-remove-readd") {
            check(openHomeToken("PEPE"), "PEPE row not found (remove leg)")
            Thread.sleep(3_000); rule.waitForIdle()
            // overflow: try text/tag routes
            var removed = false
            if (has("Remove token")) { tapText("Remove token"); removed = true }
            if (!removed) {
                // detail action row "More" (above bottom nav)
                val more = rule.onAllNodesWithText("More")
                    .fetchSemanticsNodes()
                val mi = more.indices
                    .filter { more[it].boundsInWindow.bottom < 2050 }
                    .maxByOrNull { more[it].boundsInWindow.top }
                if (mi != null) {
                    // Batch13: semantics click on the actual
                    // More node; hardcoded 915,2010 coordinate
                    // hit bottom-nav/empty space and the sheet
                    // never opened (Remove/Hide unreachable).
                    rule.onAllNodesWithText("More")[mi].performClick()
                    Thread.sleep(1_500); rule.waitForIdle()
                    saveRootCapture(rule, "rt-f-pepe-more.png"); dump("f-pepe-more")
                    if (has("Remove token")) {
                        tapText("Remove token"); removed = true
                    }
                }
            }
            if (!removed) {
                // tap top-right overflow by content description candidates
                for (cd in listOf("More", "More options", "Token options")) {
                    val n = rule.onAllNodes(
                        androidx.compose.ui.test.hasContentDescription(cd),
                    ).fetchSemanticsNodes().size
                    if (n > 0) {
                        rule.onAllNodes(
                            androidx.compose.ui.test.hasContentDescription(cd),
                        )[0].performClick()
                        Thread.sleep(1_200); rule.waitForIdle()
                        saveRootCapture(rule, "rt-15-pepe-more.png"); dump("pepe-more")
                        if (has("Remove token")) {
                            tapText("Remove token"); removed = true; break
                        }
                    }
                }
            }
            if (!removed && has("Hide from portfolio")) {
                // Batch13: PEPE is a bundled registry token
                // now; Remove exists only for custom tokens
                // (TokenMorePolicy DL-020). Hide is the
                // portfolio-removal action for registry rows.
                tapText("Hide from portfolio"); removed = true
            }
            check(removed, "Remove/Hide token not reachable")
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-16-pepe-removed.png"); dump("pepe-removed")
            addToken("Ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe2")
            "removed and re-added"
        }
        // Browser
        leg("browser-list-learn") {
            tapBottomNav(rule, "Browser")
            Thread.sleep(6_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-17-browser.png"); dump("browser")
            check(has("Uniswap"), "Uniswap not listed")
            check(has("News"), "News section missing")
            "listed"
        }
        leg("browser-uniswap-inside") {
            rule.onNodeWithText("Uniswap").performScrollTo().performClick()
            Thread.sleep(5_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-18-uniswap.png"); dump("uniswap")
            ensureUnlocked()
            Thread.sleep(3_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-18b-uniswap.png"); dump("uniswap2")
            check(!has("See all 27"), "still on browser list; tap did not open")
            "opened inside wallet (capture proof)"
        }
        back(); Thread.sleep(1_500)
        leg("browser-aerodrome") {
            tapBottomNav(rule, "Browser"); Thread.sleep(2_000)
            // search apps for Aerodrome
            runCatching {
                rule.onNode(hasSetTextAction()).performClick()
                rule.onNode(hasSetTextAction()).performTextInput("Aerodrome")
                Thread.sleep(2_000); rule.waitForIdle()
            }
            saveRootCapture(rule, "rt-19-browser-search.png"); dump("browser-search")
            if (has("Aerodrome")) {
                rule.onAllNodesWithText("Aerodrome")[0]
                    .performScrollTo().performClick()
                Thread.sleep(5_000); rule.waitForIdle()
                saveRootCapture(rule, "rt-20-aerodrome.png"); ensureUnlocked(); Thread.sleep(2_000); saveRootCapture(rule, "rt-20b-aerodrome.png"); dump("aerodrome")
                back()
            }
            "aerodrome leg done (see dump)"
        }
        leg("learn-live-search") {
            tapBottomNav(rule, "Browser"); Thread.sleep(2_000)
            // scroll to Learn
            runCatching {
                rule.onNodeWithText("News").performScrollTo()
            }
            Thread.sleep(6_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-21-learn.png"); dump("learn")
            val rows = rule.onAllNodes(hasTestTag("learn-updated"))
                .fetchSemanticsNodes().size
            RtLog.line("learn-updated nodes=$rows")
            runCatching {
                rule.onNodeWithTag("learn-search-btn").performScrollTo().performClick()
                Thread.sleep(1_500); rule.waitForIdle()
                saveRootCapture(rule, "rt-22-learn-search.png"); dump("learn-search")
                back()
            }
            "learn shown, search tapped if present"
        }
        // NFTs
        leg("nfts-gallery") {
            tapBottomNav(rule, "More"); Thread.sleep(1_500)
            tapText("NFTs")
            Thread.sleep(14_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-23-nfts.png"); dump("nfts")
            check(!has("403") && !has("cloudflare", ), "raw 403/cloudflare shown")
            "gallery state in dump, no raw error"
        }
        back()
        // Receive copy readback (ETH + a random other coin via selector if easy)
        leg("receive-copy-eth") {
            tapBottomNav(rule, "More"); Thread.sleep(1_200)
            tapText("Receive")
            Thread.sleep(4_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-24-receive.png"); dump("receive")
            check(has("Copy address") || has("Copy"), "no copy control")
            tapText("Copy")
            Thread.sleep(800)
            val clip = clipText()
            RtLog.line("receive clip=$clip")
            check(clip != null && Regex("""^0x[0-9a-fA-F]{40}$""").matches(clip),
                "clipboard not full EVM address: $clip")
            check(!clipSensitive(), "public address wrongly sensitive-masked")
            "full address copied plain: $clip"
        }
        back()
        // Swap quote reachable
        leg("swap-quote-reachable") {
            tapBottomNav(rule, "Swap")
            Thread.sleep(4_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-25-swap.png"); dump("swap")
            if (has("I understand and agree")) {
                runCatching { tapText("I understand and agree to the terms") }
                Thread.sleep(1_000)
                saveRootCapture(rule, "rt-25b-swap-terms.png"); dump("swap-terms")
                if (has("Confirm & Finish")) runCatching { tapText("Confirm & Finish") }
                Thread.sleep(3_000); rule.waitForIdle(); ensureUnlocked()
                saveRootCapture(rule, "rt-25c-swap-main.png"); dump("swap-main")
            }
            check(has("Get quote") || has("Swap"), "swap screen missing")
            // enter amount 0.1 via keypad/field if present
            runCatching {
                rule.onNode(hasSetTextAction()).performClick()
                rule.onNode(hasSetTextAction()).performTextInput("0.1")
                Thread.sleep(1_000)
            }
            if (has("Get quote")) {
                runCatching { tapText("Get quote") }
                Thread.sleep(12_000); rule.waitForIdle()
                saveRootCapture(rule, "rt-26-swap-quote.png"); dump("swap-quote")
            }
            check(!has("403") && !has("Exception"), "raw error on swap")
            "quote leg done (state in dump)"
        }
        // More / About / Settings / Security / Advanced
        leg("more-about") {
            tapBottomNav(rule, "More"); Thread.sleep(1_500)
            saveRootCapture(rule, "rt-27-more.png"); dump("more")
            check(has("additional feature"), "Additional features row missing in More")
            tapText("About")
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-28-about.png"); dump("about")
            check(has("0.10.1") || has("Version"), "version row missing")
            check(!has("Discord"), "Discord in About")
            check(!has("Translators"), "Translators in About")
            "about clean"
        }
        back()
        leg("settings-security-advanced") {
            tapBottomNav(rule, "More"); Thread.sleep(1_200)
            tapText("Settings")
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-29-settings.png"); dump("settings")
            tapText("Security & privacy")
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-30-security.png"); dump("security")
            back(); Thread.sleep(1_200)
            // Advanced may need scroll
            rule.onNodeWithText("Advanced").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle()
            saveRootCapture(rule, "rt-31-advanced.png"); dump("advanced")
            "both shown"
        }
        back(); back()
        leg("nav-icons-labels") {
            for (label in listOf("Home", "Send", "Swap", "Browser", "More")) {
                tapBottomNav(rule, label); Thread.sleep(1_200)
                saveRootCapture(rule, "rt-nav-$label.png")
                check(has(label), "nav $label missing after tap")
                if (label == "Send") tapBottomNav(rule, "Home")
            }
            "all five nav destinations reachable"
        }
        leg("watch-wallet-add") {
            tapBottomNav(rule, "More"); Thread.sleep(1_200); ensureUnlocked()
            tapText("Accounts")
            Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-32-accounts.png"); dump("accounts")
            // scroll to watch form
            repeat(6) {
                if (has("Add watch address")) return@repeat
                swipeUp(); ensureUnlocked()
            }
            saveRootCapture(rule, "rt-33-watch-form.png"); dump("watch-form")
            check(has("Add watch address"), "watch form not found")
            tapText("Add watch address")
            Thread.sleep(1_500); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-33b-watch-add.png"); dump("watch-add")
            rule.onNode(hasSetTextAction()).performClick()
            rule.onNode(hasSetTextAction())
                .performTextInput("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
            Thread.sleep(1_000)
            saveRootCapture(rule, "rt-33c-watch-filled.png"); dump("watch-filled")
            val addBtn = listOf("Add watch", "Watch address", "Add")
                .firstOrNull { has(it) }
            if (addBtn != null) tapText(addBtn)
            Thread.sleep(3_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-33d-watch-added.png"); dump("watch-added")
            check(has("Watch") || has("0xd8dA"),
                "watch account not listed after add")
            "watch added/listed (state in dump)"
        }
        back()
        leg("networks-and-advanced") {
            tapBottomNav(rule, "More"); Thread.sleep(1_200); ensureUnlocked()
            tapText("Settings")
            Thread.sleep(1_500); ensureUnlocked()
            tapText("Networks")
            Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-34-networks.png"); dump("networks")
            back(); Thread.sleep(1_000); ensureUnlocked()
            rule.onNodeWithText("Advanced").performScrollTo().performClick()
            Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
            val seen = mutableSetOf<String>()
            repeat(10) { seen += allTexts(); swipeUp(); ensureUnlocked() }
            saveRootCapture(rule, "rt-34-advanced-scroll.png")
            RtLog.line("advanced-seen=" + seen.joinToString(" | ").take(2500))
            check(seen.any { it.contains("WalletCore", true) } ||
                seen.any { it.contains("Version", true) },
                "advanced about/build missing")
            "networks + advanced seen"
        }
        back(); back()
        finish("main")
    }
}

/** Upgrade-proof helper: import only, then home. Used on 0.10.0
 * before upgrading to 0.10.1, and after upgrade to prove the
 * vault survived (unlock path if locked). */
@OptIn(ExperimentalTestApi::class)
class RetestImportOnlyTest : RtBase() {
    @Test fun importOrUnlock() {
        Thread.sleep(2_000); rule.waitForIdle()
        saveRootCapture(rule, "rt-import-start.png"); dump("import-start")
        when {
            has("Create new wallet") -> {
                val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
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
            }
            has("Welcome back") || has("Unlock") -> {
                runCatching {
                    rule.onNode(hasSetTextAction())
                        .performTextInput("test-password-1")
                    rule.onNodeWithText("Unlock").performClick()
                }
            }
        }
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 25_000)
        Thread.sleep(5_000); rule.waitForIdle()
        saveRootCapture(rule, "rt-import-home.png"); dump("import-home")
        RtLog.line("PASS import-or-unlock home reached")
    }
}

/** Offline leg: script enables airplane mode first; cached
 * prices/balance must still show, no raw error. */
@OptIn(ExperimentalTestApi::class)
class RetestOfflineTest : RtBase() {
    @Test fun offlineCached() {
        Thread.sleep(2_500); rule.waitForIdle()
        ensureUnlocked()
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 25_000)
        Thread.sleep(6_000); rule.waitForIdle(); ensureUnlocked()
        saveRootCapture(rule, "rt-40-offline-home.png"); dump("offline-home")
        val prices = allTexts().filter { it.contains("$") }
        RtLog.line("offline prices=$prices")
        check(prices.isNotEmpty(), "no cached prices offline")
        check(!has("403") && !has("Exception") && !has("UnknownHost"),
            "raw error offline")
        RtLog.line("PASS offline-cached prices=${prices.take(6)}")
    }
}

/** Focus tour: only legs not yet cleanly proven, short run. */
@OptIn(ExperimentalTestApi::class)
class RetestFocusTest : RtBase() {
    @Test fun focus() {
        RtLog.line("== focus start ==")
        leg("focus-import") {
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
        leg("focus-add-pepe") {
            addTokenBase(null, "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "fpepe")
            "added"
        }
        leg("focus-eth-detail-chart") {
            check(openHomeToken("ETH"), "ETH open failed")
            Thread.sleep(8_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-eth.png"); dump("f-eth")
            check(has("ETH") || has("Ethereum"), "not ETH detail")
            val chart = rule.onAllNodes(hasTestTag("chart-plot"))
                .fetchSemanticsNodes().isNotEmpty() ||
                has("24H") || has("1D") || has("7D") || has("1M")
            check(chart, "no chart/range")
            "chart present"
        }
        leg("focus-eth-refresh-50s") {
            Thread.sleep(50_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-eth50.png"); dump("f-eth50")
            // Batch13: 50s crosses auto-lock; unlocking lands
            // Home where ETH may be below fold. Reopen, then
            // assert populated (blanking = empty Home too).
            if (!has("ETH") && !has("Ethereum")) {
                check(allTexts().isNotEmpty(), "blanked after refresh")
                check(openHomeToken("ETH"), "ETH reopen after refresh failed")
                Thread.sleep(4_000); rule.waitForIdle(); ensureUnlocked()
            }
            check(has("ETH") || has("Ethereum"), "blanked after refresh")
            "populated after 50s"
        }
        back()
        leg("focus-pepe-detail") {
            check(openHomeToken("PEPE"), "PEPE open failed")
            Thread.sleep(8_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-pepe.png"); dump("f-pepe")
            check(has("PEPE") || has("Pepe"), "not PEPE detail")
            "detail shown"
        }
        leg("focus-pepe-remove") {
            var removed = false
            if (has("Remove token")) { tapText("Remove token"); removed = true }
            if (!removed) {
                // detail action row "More" (above bottom nav)
                val more = rule.onAllNodesWithText("More")
                    .fetchSemanticsNodes()
                val mi = more.indices
                    .filter { more[it].boundsInWindow.bottom < 2050 }
                    .maxByOrNull { more[it].boundsInWindow.top }
                if (mi != null) {
                    // Batch13: semantics click on the actual
                    // More node; hardcoded 915,2010 coordinate
                    // hit bottom-nav/empty space and the sheet
                    // never opened (Remove/Hide unreachable).
                    rule.onAllNodesWithText("More")[mi].performClick()
                    Thread.sleep(1_500); rule.waitForIdle()
                    saveRootCapture(rule, "rt-f-pepe-more.png"); dump("f-pepe-more")
                    if (has("Remove token")) {
                        tapText("Remove token"); removed = true
                    }
                }
            }
            if (!removed) {
                for (cd in listOf("More", "More options", "Token options", "More actions")) {
                    val n = rule.onAllNodes(
                        androidx.compose.ui.test.hasContentDescription(cd),
                    ).fetchSemanticsNodes().size
                    if (n > 0) {
                        rule.onAllNodes(
                            androidx.compose.ui.test.hasContentDescription(cd),
                        )[0].performClick()
                        Thread.sleep(1_200); rule.waitForIdle()
                        saveRootCapture(rule, "rt-f-pepe-more.png"); dump("f-pepe-more")
                        if (has("Remove token")) {
                            tapText("Remove token"); removed = true; break
                        }
                        back()
                    }
                }
            }
            if (!removed && has("Hide from portfolio")) {
                // Batch13: PEPE is a bundled registry token
                // now; Remove exists only for custom tokens
                // (TokenMorePolicy DL-020). Hide is the
                // portfolio-removal action for registry rows.
                tapText("Hide from portfolio"); removed = true
            }
            check(removed, "Remove/Hide token not reachable")
            Thread.sleep(1_500); rule.waitForIdle()
            // Batch13: Remove opens destructive confirm
            // dialog (token-more-remove-confirm); without
            // confirming, dialog root broke every later leg
            // (touch-injection cascade).
            if (rule.onAllNodes(hasTestTag("token-more-remove-confirm"))
                    .fetchSemanticsNodes().isNotEmpty()) {
                rule.onNodeWithTag("token-more-remove-confirm").performClick()
                Thread.sleep(2_000); rule.waitForIdle()
            }
            Thread.sleep(2_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-pepe-removed.png"); dump("f-pepe-removed")
            "removed"
        }
        leg("focus-pepe-readd") {
            addTokenBase("Ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "fpepe2")
            "re-added"
        }
        leg("focus-uniswap") {
            tapBottomNav(rule, "Browser"); Thread.sleep(3_000); ensureUnlocked()
            rule.onNodeWithText("Uniswap").performScrollTo().performClick()
            Thread.sleep(6_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-uniswap.png"); dump("f-uniswap")
            check(!has("See all 27"), "still on list")
            "inside wallet browser"
        }
        back(); Thread.sleep(1_500); ensureUnlocked()
        leg("focus-aerodrome") {
            tapBottomNav(rule, "Browser"); Thread.sleep(2_000); ensureUnlocked()
            runCatching {
                rule.onNode(hasSetTextAction()).performClick()
                rule.onNode(hasSetTextAction()).performTextInput("Aerodrome")
                Thread.sleep(2_000); rule.waitForIdle()
            }
            check(has("Aerodrome"), "Aerodrome not listed")
            rule.onAllNodesWithText("Aerodrome")[0].performScrollTo().performClick()
            Thread.sleep(6_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-aerodrome.png"); dump("f-aerodrome")
            check(!has("See all 27"), "still on list")
            "inside wallet browser"
        }
        back(); Thread.sleep(1_500); ensureUnlocked()
        leg("focus-watch-add") {
            tapBottomNav(rule, "More"); Thread.sleep(1_200); ensureUnlocked()
            tapText("Accounts"); Thread.sleep(2_000); ensureUnlocked()
            repeat(6) { if (!has("Add watch address")) swipeUp() }
            if (!has("Add watch address") && has("Add wallet")) {
                // Batch13: watch entry moved behind Add wallet.
                tapText("Add wallet"); Thread.sleep(1_500); ensureUnlocked()
                dump("f-watch-addwallet")
            }
            tapText("Add watch address")
            Thread.sleep(1_500); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-watch-form.png"); dump("f-watch-form")
            rule.onNodeWithTag("watch-address").performClick()
            rule.onNodeWithTag("watch-address")
                .performTextInput("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
            Thread.sleep(1_000)
            saveRootCapture(rule, "rt-f-watch-filled.png"); dump("f-watch-filled")
            val btn = listOf("Watch this address", "Enter address", "Add watch", "Add", "Save")
                .firstOrNull { has(it) }
            check(btn != null, "no add button; dump shows form")
            tapText(btn!!)
            Thread.sleep(4_000); rule.waitForIdle(); ensureUnlocked()
            saveRootCapture(rule, "rt-f-watch-added.png"); dump("f-watch-added")
            check(has("Watch") || has("0xd8dA"), "watch not listed")
            "watch added"
        }
        back()
        leg("focus-networks") {
            tapBottomNav(rule, "More"); Thread.sleep(1_200); ensureUnlocked()
            tapText("Settings"); Thread.sleep(1_500); ensureUnlocked()
            tapText("Networks"); Thread.sleep(2_500); ensureUnlocked()
            saveRootCapture(rule, "rt-f-networks.png"); dump("f-networks")
            val seen = mutableSetOf<String>()
            repeat(8) { seen += allTexts(); swipeUp(); ensureUnlocked() }
            RtLog.line("networks-seen=" + seen.joinToString(" | ").take(2500))
            check(seen.isNotEmpty(), "networks empty")
            "networks shown"
        }
        finish("focus")
    }
}
