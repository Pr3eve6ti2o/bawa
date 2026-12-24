package com.bawa.wallet.ui

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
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
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random

/** BATCH11 captures (THOROUGH P5/P6 re-drive): zoom/fonts,
 * token detail, Browser, memecoin add/remove, chains
 * add/remove, watch, Receive random copy, import/export,
 * tap-to-copy, splash-adjacent welcome. Test code only; no
 * main source, no strings. Sleep+poll, no waitForIdle
 * (batch8 NFT ComposeNotIdle lesson). Public test mnemonic
 * only; generated create phrase is never logged/captured. */
@OptIn(ExperimentalTestApi::class)
abstract class Batch11Base : RtBase() {
    fun sleep(ms: Long) = Thread.sleep(ms)

    fun shot(name: String) {
        try {
            // Largest root wins: sheets/toasts add small roots
            // that onRoot() can return instead of the screen
            // (batch11 run1 receive pick2/3 = 377x195 toast).
            val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            val idx = roots.indices.maxByOrNull {
                roots[it].boundsInWindow.width * roots[it].boundsInWindow.height
            } ?: 0
            val bitmap = rule.onAllNodes(isRoot())[idx]
                .captureToImage().asAndroidBitmap()
            val dir = InstrumentationRegistry.getInstrumentation()
                .targetContext.getExternalFilesDir(null)
            FileOutputStream(File(dir, name)).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            RtLog.line("SHOT $name ${bitmap.width}x${bitmap.height}")
        } catch (t: Throwable) {
            RtLog.line("SHOT-FAIL $name ${t.javaClass.simpleName}: ${t.message?.take(140)}")
        }
    }

    fun metrics(tag: String): String {
        val c = rule.activity.resources.configuration
        val dm = rule.activity.resources.displayMetrics
        val s = "densityDpi=${c.densityDpi} fontScale=${c.fontScale} " +
            "widthDp=${c.screenWidthDp} heightDp=${c.screenHeightDp} " +
            "px=${dm.widthPixels}x${dm.heightPixels}"
        RtLog.line("METRICS[$tag] $s")
        return s
    }

    fun unlockIfNeeded() {
        if (has("Welcome back")) {
            runCatching {
                rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
                rule.onNodeWithText("Unlock").performClick()
            }
            sleep(2_500)
        }
    }

    fun armAutoLock() {
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
    }

    fun tap(label: String, scroll: Boolean = false) {
        unlockIfNeeded()
        val nodes = rule.onAllNodesWithText(label)
        if (scroll) runCatching { nodes[0].performScrollTo() }
        nodes[0].performClick()
        sleep(1_400); unlockIfNeeded()
    }

    fun nav(label: String) {
        unlockIfNeeded()
        // Recovery: sub-screens (Add token) have no bottom
        // nav; back out until it composes (run1 cascade).
        repeat(3) {
            if (rule.onAllNodesWithText("Home").fetchSemanticsNodes().isEmpty()) {
                backKey(); sleep(600)
            }
        }
        tapBottomNav(rule, label); sleep(900); unlockIfNeeded()
    }

    fun backKey() {
        if (has("Welcome back")) { unlockIfNeeded(); return }
        InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        sleep(1_200); unlockIfNeeded()
    }

    fun swipe() {
        runCatching {
            rule.onRoot().performTouchInput {
                swipeUp(startY = height * 0.78f, endY = height * 0.32f)
            }
        }
        sleep(800); unlockIfNeeded()
    }

    fun tagCount(tag: String): Int = runCatching {
        rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size
    }.getOrDefault(-1)

    fun tagPrefix(prefix: String): List<String> = runCatching {
        rule.onAllNodes(
            SemanticsMatcher("tag-prefix-$prefix") {
                it.config.getOrNull(SemanticsProperties.TestTag)
                    ?.startsWith(prefix) == true
            },
            useUnmergedTree = true,
        ).fetchSemanticsNodes().mapNotNull {
            it.config.getOrNull(SemanticsProperties.TestTag)
        }
    }.getOrDefault(emptyList())

    fun poll(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            unlockIfNeeded()
            if (runCatching { cond() }.getOrDefault(false)) return true
            sleep(600)
        }
        return runCatching { cond() }.getOrDefault(false)
    }

    fun noRawError(): Boolean =
        !has("Exception") && !has("UnknownHost") && !has("403") &&
            !allTexts().any { it.contains("http://") || it.contains("https://") && it.contains("failed", true) }

    /** Open token detail via Home global search; tap first
     * result row whose text contains [rowNeedle]. */
    fun openViaSearch(query: String, rowNeedle: String): Boolean {
        nav("Home"); sleep(600)
        rule.onNodeWithTag("global-search-entry").performClick()
        sleep(1_200); unlockIfNeeded()
        runCatching {
            rule.onNodeWithTag("global-search-field").performClick()
            rule.onNode(hasSetTextAction()).performTextClearance()
            rule.onNode(hasSetTextAction()).performTextInput(query)
        }
        sleep(3_000); unlockIfNeeded()
        val nodes = rule.onAllNodesWithText(rowNeedle, substring = true)
            .fetchSemanticsNodes()
        if (nodes.isEmpty()) return false
        val idx = nodes.indices
            .filter { nodes[it].boundsInWindow.top > 280 }
            .minByOrNull { nodes[it].boundsInWindow.top } ?: 0
        rule.onAllNodesWithText(rowNeedle, substring = true)[idx].performClick()
        sleep(3_000); unlockIfNeeded()
        return true
    }

    /** Add-token drive (sleep-based addTokenBase twin). */
    fun addToken(chain: String?, contract: String, symbol: String, tag: String): String {
        nav("Home"); sleep(600)
        rule.onNodeWithTag("home-add-token").performClick()
        sleep(1_400); unlockIfNeeded()
        if (chain != null) {
            val current = listOf("Ethereum", "Base", "Solana")
                .firstOrNull { has(it) } ?: "Ethereum"
            if (current != chain) {
                rule.onAllNodesWithText(current)[0].performScrollTo().performClick()
                sleep(1_200); unlockIfNeeded()
                shot("batch11-add-$tag-chains.png"); dump("add-$tag-chains")
                runCatching {
                    rule.onNode(hasScrollAction()).performScrollToNode(hasText(chain))
                    sleep(600)
                }
                val nodes = rule.onAllNodesWithText(chain)
                check(nodes.fetchSemanticsNodes().isNotEmpty(), "chain option $chain not listed")
                nodes[nodes.fetchSemanticsNodes().size - 1].performScrollTo().performClick()
                sleep(1_200); unlockIfNeeded()
            }
        }
        rule.onNodeWithTag("addtoken-contract").performClick()
        rule.onNode(hasSetTextAction()).performTextClearance()
        rule.onNode(hasSetTextAction()).performTextInput(contract)
        rule.onNodeWithTag("addtoken-fetch").performScrollTo().performClick()
        // NB: "Add token" title starts with "Add " — the
        // unknown-symbol (pump) preview is the Add <SYMBOL>
        // button plus Decimals/No-price rows, never the title.
        val preview = poll(45_000) {
            (symbol.isNotEmpty() && has("Add $symbol")) || has("Already added") ||
                (symbol.isEmpty() && allTexts().any {
                    Regex("""^Add [A-Z0-9]{2,10}$""").matches(it)
                })
        }
        shot("batch11-add-$tag-preview.png"); dump("add-$tag-preview")
        check(preview, "no preview/Add $symbol within 45s; texts=${allTexts().take(20)}")
        val already = has("Already added") || allTexts().any { it == "Added" }
        val addTag = if (tagCount("addtoken-spl-add") > 0) "addtoken-spl-add" else "addtoken-add"
        runCatching {
            rule.onNodeWithTag("addtoken-screen-ack").performScrollTo().performClick()
            sleep(600)
        }
        if (!already) {
            rule.onNodeWithTag(addTag).performScrollTo().performClick()
            sleep(2_800); unlockIfNeeded()
        }
        shot("batch11-add-$tag-done.png"); dump("add-$tag-done")
        if (already) { backKey(); sleep(800) }
        return if (already) "already-added" else "added"
    }
}

/** Phase 1 (fresh pm clear): create flow tap-to-copy. */
@OptIn(ExperimentalTestApi::class)
class Batch11CreateCopyTest : Batch11Base() {
    @Test fun createTapToCopy() {
        RtLog.reset(); armAutoLock()
        leg("splash-welcome") {
            sleep(2_000)
            check(has("Create new wallet"), "welcome not shown: ${allTexts().take(10)}")
            shot("batch11-00-welcome.png"); dump("welcome")
            metrics("welcome")
            check(!has("additional feature") && !has("WalletConnect"), "extras wording on welcome")
            "welcome clean"
        }
        leg("create-phrase-covered") {
            tap("Create new wallet")
            check(poll(10_000) { has("Step 1 of 4") }, "step1 missing")
            shot("batch11-01-create-intro.png"); dump("create-intro")
            rule.onNodeWithTag("backup-intro-continue").performClick()
            sleep(1_200)
            check(poll(10_000) { has("Step 2 of 4") }, "step2 missing")
            check(has("Reveal words"), "reveal missing")
            shot("batch11-02-phrase-covered.png"); dump("phrase-covered")
            "covered by default"
        }
        var phrase = ""
        leg("phrase-reveal-24") {
            rule.onNodeWithTag("backup-reveal").performScrollTo().performClick()
            sleep(1_000)
            val cell = Regex("""^(\d+)\.\s+(.+)$""")
            val words = allTexts().mapNotNull { t ->
                cell.matchEntire(t)?.let { it.groupValues[1].toInt() to it.groupValues[2] }
            }.toMap()
            check(words.size == 24, "cells=${words.size}")
            check(has("Tap words to copy"), "copy hint missing: ${allTexts().take(12)}")
            check(has("clears itself after"), "auto-clear warning missing")
            phrase = (1..24).joinToString(" ") { words.getValue(it) }
            // No shot/dump while revealed: phrase stays off artefacts.
            "24 words + tap-to-copy hint + auto-clear warning (words not logged)"
        }
        leg("phrase-tap-copy-clipboard") {
            rule.onNodeWithTag("backup-copy-words").performScrollTo().performClick()
            sleep(900)
            check(has("Copied"), "no Copied feedback")
            val clip = clipText()
            check(clip == phrase, "clipboard != phrase (len=${clip?.length})")
            check(clipSensitive(), "IS_SENSITIVE not set")
            "clipboard readback == phrase, IS_SENSITIVE=true"
        }
        leg("phrase-clipboard-autoclear") {
            sleep(33_000)
            val clip = clipText()
            check(clip.isNullOrEmpty(), "clipboard still holds phrase after 33s")
            "auto-cleared"
        }
        finish("batch11-create-copy")
    }
}

/** Phase 2 (fresh pm clear): import + full P5/P6 tour. */
@OptIn(ExperimentalTestApi::class)
class Batch11CaptureTest : Batch11Base() {
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test fun batch11Tour() {
        RtLog.reset(); armAutoLock()
        leg("setup-import") {
            sleep(2_000)
            if (has("Create new wallet")) {
                shot("batch11-03-welcome-import.png"); dump("welcome-import")
                tap("Import recovery phrase")
                check(poll(10_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }, "phrase field missing")
                rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
                tap("Continue")
                check(poll(10_000) { has("Create wallet") }, "password step missing")
                val f = rule.onAllNodes(hasSetTextAction())
                f[0].performTextInput("test-password-1")
                f[1].performTextInput("test-password-1")
                tap("Create wallet")
                check(poll(15_000) { tagCount("ready-skip") > 0 }, "ready step missing")
                rule.onNodeWithTag("ready-skip").performClick()
            } else unlockIfNeeded()
            check(poll(25_000) { tagCount("home-balance-label") > 0 }, "home not reached")
            armAutoLock()
            sleep(10_000); unlockIfNeeded()
            shot("batch11-04-home.png"); dump("home")
            val m = metrics("home")
            check(!has("Berachain") && !has("Fantom"), "dead chain on home")
            check(!has("Zero balance") && !has("additional feature"), "bloat wording on home")
            "home reached $m prices=" + allTexts().filter { it.contains("$") }.take(5)
        }
        leg("token-detail-eth-ranges") {
            check(openViaSearch("ETH", "Ethereum"), "ETH search row missing")
            sleep(7_000); unlockIfNeeded()
            shot("batch11-05-eth-detail.png"); dump("eth-detail")
            check(has("Send") && has("Swap") && has("Receive"), "detail actions missing")
            val plot = tagCount("chart-plot")
            check(plot > 0 || has("24H"), "chart missing")
            for ((range, file) in listOf(
                "7D" to "batch11-06-eth-7d.png",
                "30D" to "batch11-07-eth-30d.png",
                "Candles" to "batch11-08-eth-candles.png",
                "24H" to "batch11-09-eth-24h.png",
            )) {
                if (has(range)) {
                    runCatching { rule.onAllNodesWithText(range)[0].performClick() }
                    sleep(3_500); unlockIfNeeded()
                    shot(file); dump("eth-$range")
                } else RtLog.line("range $range absent")
            }
            swipe(); shot("batch11-10-eth-scroll.png"); dump("eth-scroll")
            check(noRawError(), "raw error on ETH detail")
            "chart-plot=$plot ranges driven"
        }
        backKey(); sleep(600)
        leg("browser-list-search-learn") {
            nav("Browser"); sleep(3_500); unlockIfNeeded()
            shot("batch11-11-browser.png"); dump("browser")
            check(has("Uniswap") && has("Search apps"), "browser list missing")
            check(noRawError(), "raw error on browser")
            // Scroll proof: About this list must compose.
            runCatching { rule.onNodeWithText("About this list").performScrollTo() }
            sleep(1_200); unlockIfNeeded()
            shot("batch11-12-browser-scroll.png"); dump("browser-scroll")
            val learnSeen = has("News")
            // Search apps filter.
            nav("Browser"); sleep(800)
            val searched = runCatching {
                rule.onNode(hasSetTextAction()).performClick()
                rule.onNode(hasSetTextAction()).performTextInput("Aerodrome")
                sleep(2_200); unlockIfNeeded()
                shot("batch11-13-browser-search.png"); dump("browser-search")
                val found = has("Aerodrome")
                rule.onNode(hasSetTextAction()).performTextClearance()
                sleep(1_200); unlockIfNeeded()
                found
            }.getOrDefault(false)
            "learnSeen=$learnSeen aerodromeSearch=$searched"
        }
        leg("browser-uniswap-inside") {
            nav("Browser"); sleep(1_500); unlockIfNeeded()
            rule.onNodeWithText("Uniswap").performScrollTo().performClick()
            sleep(7_000); unlockIfNeeded()
            shot("batch11-14-uniswap-inside.png"); dump("uniswap-inside")
            check(!has("See all 27"), "still on browser list; tap did not open")
            check(noRawError(), "raw error inside Uniswap")
            "opened inside wallet browser"
        }
        backKey(); sleep(1_000)
        leg("browser-learn-search") {
            nav("Browser"); sleep(1_500); unlockIfNeeded()
            runCatching { rule.onNodeWithText("News").performScrollTo() }
            sleep(4_000); unlockIfNeeded()
            shot("batch11-15-learn.png"); dump("learn")
            val updated = tagCount("learn-updated")
            var searchOpened = false
            if (tagCount("learn-search-btn") > 0) {
                runCatching {
                    rule.onNodeWithTag("learn-search-btn").performScrollTo().performClick()
                    sleep(1_800); unlockIfNeeded()
                    shot("batch11-16-learn-search.png"); dump("learn-search")
                    searchOpened = true
                    backKey()
                }
            }
            "learn-updated nodes=$updated searchOpened=$searchOpened"
        }
        leg("memecoin-add-pepe") {
            val r = addToken(null, "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe")
            "PEPE $r"
        }
        leg("memecoin-add-pump") {
            val r = addToken("Solana", "62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump", "", "pump")
            "pump mint $r"
        }
        leg("home-memecoin-tiny-price") {
            nav("Home"); sleep(5_000); unlockIfNeeded()
            val seen = mutableSetOf<String>()
            repeat(16) {
                seen += allTexts()
                if (seen.any { it == "PEPE" } &&
                    seen.any { t -> t.any { it in "₀₁₂₃₄₅₆₇₈₉" } }
                ) return@repeat
                swipe()
            }
            shot("batch11-17-home-memes.png")
            RtLog.line("home-seen=" + seen.joinToString(" | ").take(2200))
            val sub = seen.filter { t -> t.any { it in "₀₁₂₃₄₅₆₇₈₉" } }
            val tiny = seen.filter { Regex("""\$0\.0{3,}\d""").containsMatchIn(it) }
            RtLog.line("subscript=$sub tinyPlain=$tiny")
            check(seen.any { it == "PEPE" }, "PEPE row not on home")
            "PEPE row present subscript=$sub"
        }
        leg("pepe-detail-chart-tiny") {
            check(openViaSearch("PEPE", "Pepe"), "PEPE search row missing")
            sleep(8_000); unlockIfNeeded()
            shot("batch11-18-pepe-detail.png"); dump("pepe-detail")
            check(has("PEPE") || has("Pepe"), "not PEPE detail")
            val sub = allTexts().filter { t -> t.any { it in "₀₁₂₃₄₅₆₇₈₉" } }
            check(noRawError(), "raw error on PEPE detail")
            "detail shown chart-plot=${tagCount("chart-plot")} subscript=$sub"
        }
        leg("pepe-remove") {
            var removed = false
            if (has("Remove token")) { tap("Remove token", scroll = true); removed = true }
            if (!removed) {
                // Detail action row More (above bottom nav).
                runCatching {
                    rule.onRoot().performTouchInput { click(Offset(915f, 2010f)) }
                }
                sleep(1_600); unlockIfNeeded()
                shot("batch11-19-pepe-more.png"); dump("pepe-more")
                if (has("Remove token")) { tap("Remove token", scroll = true); removed = true }
            }
            if (!removed) {
                for (cd in listOf("More", "More options", "Token options", "More actions")) {
                    if (rule.onAllNodes(hasContentDescription(cd)).fetchSemanticsNodes().isNotEmpty()) {
                        rule.onAllNodes(hasContentDescription(cd))[0].performClick()
                        sleep(1_400); unlockIfNeeded()
                        shot("batch11-19-pepe-more.png"); dump("pepe-more-cd")
                        if (has("Remove token")) { tap("Remove token", scroll = true); removed = true; break }
                        backKey()
                    }
                }
            }
            check(removed, "Remove token not reachable; texts=${allTexts().take(25)}")
            sleep(1_500); unlockIfNeeded()
            // Confirm dialog if present.
            for (label in listOf("Remove", "Confirm", "Yes")) {
                if (has(label) && !has("Remove token")) {
                    runCatching { tap(label) }; break
                }
            }
            sleep(2_000); unlockIfNeeded()
            shot("batch11-20-pepe-removed.png"); dump("pepe-removed")
            "removed via detail More"
        }
        leg("pepe-readd-proves-removal") {
            val r = addToken("Ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe2")
            check(r == "added", "re-add said $r — removal did not stick")
            "re-added after removal"
        }
        leg("chains-add-remove-anvil") {
            nav("More"); tap("Settings", scroll = true); sleep(1_200)
            runCatching { rule.onNodeWithTag("settings-hub-networks").performScrollTo() }
            rule.onNodeWithTag("settings-hub-networks").performClick()
            sleep(1_800); unlockIfNeeded()
            shot("batch11-21-networks.png"); dump("networks")
            check(poll(10_000) { tagCount("net-name") > 0 }, "networks form missing")
            // Built-ins expander: dead chains must not list.
            runCatching {
                rule.onNodeWithTag("networks-intro-details").performScrollTo().performClick()
                sleep(1_200); unlockIfNeeded()
                shot("batch11-22-networks-builtins.png"); dump("networks-builtins")
                rule.onNodeWithTag("networks-intro-details").performClick()
                sleep(800)
            }
            check(!has("Berachain") && !has("Fantom"), "dead chain listed in Networks")
            fun field(tag: String, value: String) {
                rule.onNodeWithTag(tag).performScrollTo().performClick()
                runCatching { rule.onNodeWithTag(tag).performTextClearance() }
                rule.onNodeWithTag(tag).performTextInput(value)
                sleep(300)
            }
            field("net-name", "Anvil Local")
            field("net-chain-id", "31337")
            field("net-rpc", "http://10.0.2.2:8545")
            field("net-symbol", "ETH")
            shot("batch11-23-networks-filled.png"); dump("networks-filled")
            rule.onNodeWithTag("net-add").performScrollTo().performClick()
            val added = poll(30_000) { has("Anvil Local added") || tagCount("net-remove-31337") > 0 }
            shot("batch11-24-networks-added.png"); dump("networks-added")
            check(added, "custom chain not added; texts=${allTexts().take(25)}")
            // Remove: two-step Remove -> Remove?
            var removeTag = "net-remove-31337"
            if (tagCount(removeTag) == 0) {
                repeat(8) { if (tagCount(removeTag) == 0) swipe() }
            }
            // Row may be above the form; scroll hunt both ways.
            if (tagCount(removeTag) == 0) {
                runCatching { rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(removeTag)) }
                sleep(800)
            }
            check(tagCount(removeTag) > 0, "net-remove-31337 not found after add")
            rule.onNodeWithTag(removeTag).performScrollTo().performClick()
            sleep(1_000); unlockIfNeeded()
            shot("batch11-25-networks-remove-confirm.png"); dump("networks-remove-confirm")
            check(has("Remove?"), "two-step Remove? confirm missing")
            rule.onNodeWithTag(removeTag).performClick()
            sleep(2_000); unlockIfNeeded()
            shot("batch11-26-networks-removed.png"); dump("networks-removed")
            check(tagCount(removeTag) == 0, "custom chain still listed after remove")
            "Anvil Local 31337 added live-checked, removed two-step"
        }
        backKey(); sleep(600)
        leg("watch-add-remove") {
            nav("More"); tap("Accounts", scroll = true); sleep(2_500); unlockIfNeeded()
            shot("batch11-27-accounts.png"); dump("accounts")
            repeat(8) { if (!has("Add watch address")) swipe() }
            check(has("Add watch address"), "watch entry missing; texts=${allTexts().take(25)}")
            tap("Add watch address", scroll = true)
            sleep(1_600); unlockIfNeeded()
            shot("batch11-28-watch-form.png"); dump("watch-form")
            rule.onNodeWithTag("watch-address").performClick()
            rule.onNodeWithTag("watch-address")
                .performTextInput("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
            sleep(900)
            shot("batch11-29-watch-filled.png"); dump("watch-filled")
            val btn = listOf("Watch this address", "Enter address", "Add watch", "Add", "Save")
                .firstOrNull { has(it) }
            check(btn != null, "no watch add button; texts=${allTexts().take(25)}")
            tap(btn!!, scroll = true)
            sleep(4_000); unlockIfNeeded()
            shot("batch11-30-watch-added.png"); dump("watch-added")
            val rows = tagPrefix("watch-row-")
            check(rows.isNotEmpty() || has("Watch"), "watch row not listed")
            // Remove via overflow menu (do not select the row).
            val id = rows.firstOrNull()?.removePrefix("watch-row-")
            var removedWatch = false
            if (id != null && tagCount("watch-overflow-$id") > 0) {
                rule.onNodeWithTag("watch-overflow-$id").performScrollTo().performClick()
                sleep(1_400); unlockIfNeeded()
                shot("batch11-31-watch-menu.png"); dump("watch-menu")
                if (tagCount("watch-remove-$id") > 0) {
                    rule.onNodeWithTag("watch-remove-$id").performClick()
                    sleep(2_500); unlockIfNeeded()
                    removedWatch = tagPrefix("watch-row-").isEmpty()
                }
            }
            shot("batch11-32-watch-removed.png"); dump("watch-removed")
            "watch added rows=$rows removed=$removedWatch"
        }
        runCatching { rule.onNodeWithTag("accounts-close").performClick() }
        sleep(1_000); unlockIfNeeded()
        leg("receive-random-copy") {
            nav("More"); tap("Receive", scroll = true)
            sleep(4_000); unlockIfNeeded()
            shot("batch11-33-receive.png"); dump("receive")
            check(tagCount("receive-copy") > 0 || has("Copy"), "receive copy missing")
            // Enumerate selector assets, seeded-random pick 3.
            rule.onNodeWithTag("receive-asset-selector-row").performScrollTo().performClick()
            sleep(1_800); unlockIfNeeded()
            shot("batch11-34-receive-selector.png"); dump("receive-selector")
            val assets = tagPrefix("receive-asset-")
                .filter { it != "receive-asset-selector" && it != "receive-asset-selector-row" }
                .distinct()
            RtLog.line("receive assets visible=$assets")
            check(assets.isNotEmpty(), "no receive assets in selector")
            val picks = assets.shuffled(Random(11)).take(3)
            RtLog.line("receive seeded-random picks=$picks")
            backKey(); sleep(800)
            val results = mutableListOf<String>()
            for ((i, asset) in picks.withIndex()) {
                rule.onNodeWithTag("receive-asset-selector-row").performScrollTo().performClick()
                sleep(1_600); unlockIfNeeded()
                runCatching {
                    rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(asset))
                    sleep(700)
                }
                rule.onNodeWithTag(asset).performScrollTo().performClick()
                sleep(2_500); unlockIfNeeded()
                shot("batch11-35-receive-pick${i + 1}.png"); dump("receive-pick${i + 1}")
                val qr = tagCount("receive-qr-inspect") + tagCount("receive-qr-placeholder")
                rule.onNodeWithTag("receive-copy").performScrollTo().performClick()
                sleep(900); unlockIfNeeded()
                val clip = clipText() ?: ""
                val kind = when {
                    Regex("""^0x[0-9a-fA-F]{40}$""").matches(clip) -> "evm"
                    clip.startsWith("bc1") -> "btc-bech32"
                    Regex("""^[1-9A-HJ-NP-Za-km-z]{32,44}$""").matches(clip) -> "base58"
                    else -> "other(len=${clip.length},head=${clip.take(6)})"
                }
                check(clip.length >= 26, "clipboard too short for $asset: len=${clip.length}")
                check(!clipSensitive(), "public address wrongly sensitive for $asset")
                results += "$asset->$kind qrNodes=$qr"
            }
            "random receive copies: $results"
        }
        backKey(); sleep(600)
        leg("import-export-backup-file") {
            nav("More"); tap("Settings", scroll = true); sleep(1_200)
            runCatching { rule.onNodeWithTag("settings-hub-security").performScrollTo() }
            rule.onNodeWithTag("settings-hub-security").performClick()
            sleep(1_800); unlockIfNeeded()
            shot("batch11-36-security.png"); dump("security")
            runCatching { rule.onNodeWithTag("backup-export-start").performScrollTo() }
            sleep(800)
            check(tagCount("backup-export-start") > 0, "export entry missing; texts=${allTexts().take(25)}")
            shot("batch11-37-backup-section.png"); dump("backup-section")
            // Export: wrong wallet password -> clean refusal.
            rule.onNodeWithTag("backup-export-start").performClick()
            sleep(1_200); unlockIfNeeded()
            fun field(tag: String, value: String) {
                rule.onNodeWithTag(tag).performScrollTo().performClick()
                runCatching { rule.onNodeWithTag(tag).performTextClearance() }
                rule.onNodeWithTag(tag).performTextInput(value)
                sleep(250)
            }
            field("backup-export-wallet-password", "wrong-password-9")
            field("backup-export-password", "backup-pass-11")
            field("backup-export-confirm", "backup-pass-11")
            shot("batch11-38-export-form.png"); dump("export-form")
            rule.onNodeWithTag("backup-export-run").performScrollTo().performClick()
            sleep(2_000); unlockIfNeeded()
            shot("batch11-39-export-wrong-pw.png"); dump("export-wrong-pw")
            check(has("Wrong wallet password"), "wrong-pw refusal missing; texts=${allTexts().take(20)}")
            check(noRawError(), "raw error on export refusal")
            // Export: correct -> SAF picker launches, cancel it.
            field("backup-export-wallet-password", "test-password-1")
            field("backup-export-password", "backup-pass-11")
            field("backup-export-confirm", "backup-pass-11")
            rule.onNodeWithTag("backup-export-run").performScrollTo().performClick()
            val picker = poll(20_000) { tagCount("backup-export-run") == 0 }
            sleep(2_000)
            shot("batch11-40-export-picker.png"); dump("export-picker")
            RtLog.line("export SAF picker launched=$picker")
            backKey(); sleep(1_500); unlockIfNeeded()
            shot("batch11-41-export-picker-cancelled.png"); dump("export-cancelled")
            val backInForm = tagCount("backup-export-run") > 0 || has("Save backup")
            // Leave export form.
            if (has("Cancel")) runCatching { tap("Cancel", scroll = true) }
            sleep(1_000); unlockIfNeeded()
            // Import: decrypt with no file -> clean refusal.
            runCatching { rule.onNodeWithTag("backup-import-start").performScrollTo() }
            check(tagCount("backup-import-start") > 0, "import entry missing after export cancel")
            rule.onNodeWithTag("backup-import-start").performClick()
            sleep(1_200); unlockIfNeeded()
            shot("batch11-42-import-form.png"); dump("import-form")
            rule.onNodeWithTag("backup-import-preview").performScrollTo().performClick()
            sleep(1_800); unlockIfNeeded()
            shot("batch11-43-import-no-file.png"); dump("import-no-file")
            check(has("Choose the backup file first"), "no-file refusal missing; texts=${allTexts().take(20)}")
            // Import picker launches, cancel it.
            rule.onNodeWithTag("backup-import-pick").performScrollTo().performClick()
            val importPicker = poll(15_000) { tagCount("backup-import-pick") == 0 }
            sleep(2_000)
            shot("batch11-44-import-picker.png"); dump("import-picker")
            RtLog.line("import SAF picker launched=$importPicker")
            backKey(); sleep(1_500); unlockIfNeeded()
            shot("batch11-45-import-picker-cancelled.png"); dump("import-cancelled")
            if (has("Cancel")) runCatching { tap("Cancel", scroll = true) }
            sleep(800)
            "export wrong-pw refused, SAF picker=$picker cancelBack=$backInForm; " +
                "import no-file refused, SAF picker=$importPicker"
        }
        leg("final-home-clean") {
            nav("Home"); sleep(4_000); unlockIfNeeded()
            shot("batch11-46-home-final.png"); dump("home-final")
            check(tagCount("home-balance-label") > 0, "home not reached at end")
            check(noRawError(), "raw error on final home")
            "home clean"
        }
        finish("batch11")
    }
}

/** Phase 3: scale re-drive. Prefix from instrumentation arg
 * "prefix" (batch11-font13 / batch11-density480). Wallet
 * must already exist (phase 2 state). */
@OptIn(ExperimentalTestApi::class)
class Batch11ScaleTest : Batch11Base() {
    @Test fun scaleDrive() {
        val prefix = InstrumentationRegistry.getArguments()
            .getString("prefix") ?: "batch11-scale"
        RtLog.line("== scale drive $prefix ==")
        armAutoLock()
        leg("$prefix-home") {
            sleep(2_500); unlockIfNeeded()
            nav("Home"); sleep(5_000); unlockIfNeeded()
            shot("$prefix-home.png"); dump("$prefix-home")
            val m = metrics(prefix)
            check(tagCount("home-balance-label") > 0, "home missing at scale")
            check(!has("Berachain") && !has("Fantom"), "dead chain at scale")
            "home at scale $m"
        }
        leg("$prefix-eth-detail") {
            check(openViaSearch("ETH", "Ethereum"), "ETH row missing at scale")
            sleep(7_000); unlockIfNeeded()
            shot("$prefix-eth-detail.png"); dump("$prefix-eth")
            check(has("Send") && has("Receive"), "detail actions missing at scale")
            swipe(); shot("$prefix-eth-scroll.png"); dump("$prefix-eth-scroll")
            "detail at scale chart-plot=${tagCount("chart-plot")}"
        }
        backKey(); sleep(600)
        leg("$prefix-browser-more") {
            nav("Browser"); sleep(3_500); unlockIfNeeded()
            shot("$prefix-browser.png"); dump("$prefix-browser")
            check(has("Browser"), "browser missing at scale")
            nav("More"); sleep(1_400); unlockIfNeeded()
            shot("$prefix-more.png"); dump("$prefix-more")
            check(has("NFTs") && has("Settings"), "More rows missing at scale")
            check(noRawError(), "raw error at scale")
            "browser+more at scale"
        }
        nav("Home")
        finish(prefix)
    }
}

/** Phase 2b retry: legs that failed in run1 from drive bugs
 * (pump preview poll matched the "Add token" title; watch
 * section starts collapsed behind accounts-watch-toggle),
 * plus Receive v2 (scroll-collect selector, seeded picks)
 * and the EVM already-added fix proof. Existing wallet. */
@OptIn(ExperimentalTestApi::class)
class Batch11RetryTest : Batch11Base() {
    @Test fun retry() {
        RtLog.line("== batch11 retry ==")
        armAutoLock()
        leg("retry-pump-remove-readd") {
            // Run1's stray coord tap added the pump mint; remove
            // it via the Added Solana tokens list, then add it
            // cleanly through the preview button.
            nav("Home"); sleep(600)
            rule.onNodeWithTag("home-add-token").performClick()
            sleep(1_400); unlockIfNeeded()
            val current = listOf("Ethereum", "Base", "Solana")
                .firstOrNull { has(it) } ?: "Ethereum"
            if (current != "Solana") {
                rule.onAllNodesWithText(current)[0].performScrollTo().performClick()
                sleep(1_200); unlockIfNeeded()
                runCatching {
                    rule.onNode(hasScrollAction()).performScrollToNode(hasText("Solana"))
                    sleep(600)
                }
                val nodes = rule.onAllNodesWithText("Solana")
                nodes[nodes.fetchSemanticsNodes().size - 1].performScrollTo().performClick()
                sleep(1_400); unlockIfNeeded()
            }
            val removeTag = "addtoken-spl-remove-62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump"
            shot("batch11-59-pump-added-list.png"); dump("retry-pump-list")
            if (tagCount(removeTag) > 0) {
                rule.onNodeWithTag(removeTag).performScrollTo().performClick()
                sleep(2_000); unlockIfNeeded()
                shot("batch11-60-pump-removed.png"); dump("retry-pump-removed")
            }
            backKey(); sleep(800)
            val r = addToken("Solana", "62SB6LkPZ4F5rvKvxvJURcRiQZ4BVwnfQKDK8qBpump", "", "pump2")
            check(r == "added", "pump re-add said $r")
            "pump mint removed via list, re-added via preview"
        }
        leg("retry-home-memecoin-tiny") {
            nav("Home"); sleep(5_000); unlockIfNeeded()
            val seen = mutableSetOf<String>()
            repeat(20) {
                seen += allTexts()
                if (seen.any { it == "PEPE" } &&
                    seen.any { t -> t.any { it in "₀₁₂₃₄₅₆₇₈₉" } }
                ) return@repeat
                swipe()
            }
            shot("batch11-47-home-memes.png")
            RtLog.line("retry-home-seen=" + seen.joinToString(" | ").take(2600))
            val sub = seen.filter { t -> t.any { it in "₀₁₂₃₄₅₆₇₈₉" } }
            RtLog.line("retry-subscript=$sub")
            check(seen.any { it == "PEPE" }, "PEPE row not on home; seen=${seen.take(40)}")
            "PEPE row present subscript=$sub pumpRow=${seen.any { it == "62SB" }}"
        }
        leg("retry-pepe-detail") {
            check(openViaSearch("PEPE", "Pepe"), "PEPE search row missing")
            sleep(8_000); unlockIfNeeded()
            shot("batch11-48-pepe-detail.png"); dump("retry-pepe-detail")
            check(has("PEPE") || has("Pepe"), "not PEPE detail")
            val sub = allTexts().filter { t -> t.any { it in "₀₁₂₃₄₅₆₇₈₉" } }
            check(noRawError(), "raw error on PEPE detail")
            "detail chart-plot=${tagCount("chart-plot")} subscript=$sub"
        }
        leg("retry-pepe-remove") {
            var removed = false
            if (has("Remove token")) { tap("Remove token", scroll = true); removed = true }
            if (!removed) {
                runCatching {
                    rule.onRoot().performTouchInput { click(Offset(915f, 2010f)) }
                }
                sleep(1_600); unlockIfNeeded()
                shot("batch11-49-pepe-more.png"); dump("retry-pepe-more")
                if (has("Remove token")) { tap("Remove token", scroll = true); removed = true }
            }
            if (!removed) {
                for (cd in listOf("More", "More options", "Token options", "More actions")) {
                    if (rule.onAllNodes(hasContentDescription(cd)).fetchSemanticsNodes().isNotEmpty()) {
                        rule.onAllNodes(hasContentDescription(cd))[0].performClick()
                        sleep(1_400); unlockIfNeeded()
                        shot("batch11-49-pepe-more.png"); dump("retry-pepe-more-cd")
                        if (has("Remove token")) { tap("Remove token", scroll = true); removed = true; break }
                        backKey()
                    }
                }
            }
            check(removed, "Remove token not reachable; texts=${allTexts().take(25)}")
            sleep(1_500); unlockIfNeeded()
            for (label in listOf("Remove", "Confirm", "Yes")) {
                if (has(label) && !has("Remove token")) {
                    runCatching { tap(label) }; break
                }
            }
            sleep(2_500); unlockIfNeeded()
            shot("batch11-50-pepe-removed.png"); dump("retry-pepe-removed")
            "removed via detail More"
        }
        leg("retry-pepe-readd") {
            val r = addToken("Ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe3")
            check(r == "added", "re-add said $r — removal did not stick")
            "re-added after removal"
        }
        leg("retry-pepe-already-added-state") {
            val r = addToken("Ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe4")
            check(r == "already-added", "second preview said $r, expected already-added (batch11 fix)")
            backKey(); sleep(800)
            "EVM preview now says Added/Already added like SPL"
        }
        leg("retry-watch-add-remove") {
            nav("More"); tap("Accounts", scroll = true); sleep(2_500); unlockIfNeeded()
            if (tagCount("accounts-watch-toggle") > 0) {
                rule.onNodeWithTag("accounts-watch-toggle").performScrollTo().performClick()
                sleep(1_400); unlockIfNeeded()
            }
            shot("batch11-51-watch-section.png"); dump("retry-watch-section")
            repeat(8) { if (!has("Add watch address")) swipe() }
            check(has("Add watch address"), "watch entry missing; texts=${allTexts().take(25)}")
            tap("Add watch address", scroll = true)
            sleep(1_600); unlockIfNeeded()
            shot("batch11-52-watch-form.png"); dump("retry-watch-form")
            rule.onNodeWithTag("watch-address").performClick()
            rule.onNodeWithTag("watch-address")
                .performTextInput("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045")
            sleep(900)
            shot("batch11-53-watch-filled.png"); dump("retry-watch-filled")
            val btn = listOf("Watch this address", "Enter address", "Add watch", "Add", "Save")
                .firstOrNull { has(it) }
            check(btn != null, "no watch add button; texts=${allTexts().take(25)}")
            tap(btn!!, scroll = true)
            sleep(4_000); unlockIfNeeded()
            shot("batch11-54-watch-added.png"); dump("retry-watch-added")
            val rows = tagPrefix("watch-row-")
            check(rows.isNotEmpty() || has("Watch"), "watch row not listed")
            val id = rows.firstOrNull()?.removePrefix("watch-row-")
            var removedWatch = false
            if (id != null) {
                if (tagCount("watch-overflow-$id") == 0) {
                    runCatching {
                        rule.onNode(hasScrollAction())
                            .performScrollToNode(hasTestTag("watch-overflow-$id"))
                    }
                    sleep(800)
                }
                if (tagCount("watch-overflow-$id") > 0) {
                    rule.onNodeWithTag("watch-overflow-$id").performScrollTo().performClick()
                    sleep(1_400); unlockIfNeeded()
                    shot("batch11-55-watch-menu.png"); dump("retry-watch-menu")
                    if (tagCount("watch-remove-$id") > 0) {
                        rule.onNodeWithTag("watch-remove-$id").performClick()
                        sleep(2_500); unlockIfNeeded()
                        removedWatch = tagPrefix("watch-row-").isEmpty()
                    }
                }
            }
            shot("batch11-56-watch-removed.png"); dump("retry-watch-removed")
            check(removedWatch, "watch row still listed after remove")
            "watch added rows=$rows removed=true"
        }
        runCatching { rule.onNodeWithTag("accounts-close").performClick() }
        sleep(1_000); unlockIfNeeded()
        leg("retry-receive-random-copy-v2") {
            nav("More"); tap("Receive", scroll = true)
            sleep(4_000); unlockIfNeeded()
            rule.onNodeWithTag("receive-asset-selector-row").performScrollTo().performClick()
            sleep(1_800); unlockIfNeeded()
            val assets = mutableSetOf<String>()
            repeat(14) {
                assets += tagPrefix("receive-asset-")
                    .filter { !it.contains("selector") }
                val before = assets.size
                runCatching {
                    rule.onRoot().performTouchInput {
                        swipeUp(startY = height * 0.82f, endY = height * 0.30f)
                    }
                }
                sleep(700); unlockIfNeeded()
                if (assets.size == before && it > 4) return@repeat
            }
            assets += tagPrefix("receive-asset-").filter { !it.contains("selector") }
            shot("batch11-57-receive-selector-scrolled.png"); dump("retry-receive-selector")
            RtLog.line("receive assets collected=${assets.size} $assets")
            check(assets.size >= 8, "selector collection too small: $assets")
            val picks = assets.sorted().shuffled(Random(11)).take(3)
            RtLog.line("receive v2 seeded-random picks=$picks")
            backKey(); sleep(800)
            val results = mutableListOf<String>()
            for ((i, asset) in picks.withIndex()) {
                rule.onNodeWithTag("receive-asset-selector-row").performScrollTo().performClick()
                sleep(1_600); unlockIfNeeded()
                var found = tagCount(asset) > 0
                repeat(16) {
                    if (!found) {
                        runCatching {
                            rule.onRoot().performTouchInput {
                                swipeUp(startY = height * 0.82f, endY = height * 0.30f)
                            }
                        }
                        sleep(600); unlockIfNeeded()
                        found = tagCount(asset) > 0
                    }
                }
                check(found, "asset $asset not reachable in selector")
                rule.onNodeWithTag(asset).performScrollTo().performClick()
                sleep(2_500); unlockIfNeeded()
                shot("batch11-58-receive-v2-pick${i + 1}.png"); dump("retry-receive-pick${i + 1}")
                val qr = tagCount("receive-qr-inspect") + tagCount("receive-qr-placeholder")
                rule.onNodeWithTag("receive-copy").performScrollTo().performClick()
                sleep(900); unlockIfNeeded()
                val clip = clipText() ?: ""
                val kind = when {
                    Regex("""^0x[0-9a-fA-F]{40}$""").matches(clip) -> "evm"
                    clip.startsWith("bc1") -> "btc-bech32"
                    Regex("""^[1-9A-HJ-NP-Za-km-z]{32,44}$""").matches(clip) -> "base58"
                    else -> "other(len=${clip.length},head=${clip.take(6)})"
                }
                check(clip.length >= 26, "clipboard too short for $asset: len=${clip.length}")
                check(!clipSensitive(), "public address wrongly sensitive for $asset")
                results += "$asset->$kind qrNodes=$qr"
            }
            "random receive v2 copies: $results"
        }
        backKey(); sleep(600)
        runCatching { nav("Home") }
        finish("batch11-retry")
    }
}

/** Phase 2c: PEPE remove via detail More semantics click
 * (coord tap missed in retry run) + BTC/SOL Receive copy. */
@OptIn(ExperimentalTestApi::class)
class Batch11Retry2Test : Batch11Base() {
    @Test fun retry2() {
        RtLog.line("== batch11 retry2 ==")
        armAutoLock()
        leg("retry2-pepe-remove-readd") {
            check(openViaSearch("PEPE", "Pepe"), "PEPE search row missing")
            sleep(7_000); unlockIfNeeded()
            shot("batch11-61-pepe-detail.png"); dump("retry2-pepe-detail")
            val more = rule.onAllNodesWithText("More").fetchSemanticsNodes()
            RtLog.line("More nodes bounds=" + more.map { it.boundsInWindow.toString() })
            val mi = more.indices
                .filter { more[it].boundsInWindow.bottom < 2100 }
                .maxByOrNull { more[it].boundsInWindow.top }
            check(mi != null, "detail More action not found")
            runCatching { rule.onAllNodesWithText("More")[mi!!].performScrollTo() }
            rule.onAllNodesWithText("More")[mi!!].performClick()
            sleep(1_800); unlockIfNeeded()
            shot("batch11-62-pepe-more-sheet.png"); dump("retry2-pepe-sheet")
            // Sheet is a separate root: allTexts()/has() walk
            // the main root only; onAllNodesWithText crosses.
            val sheetRows = rule.onAllNodesWithText("Remove token")
                .fetchSemanticsNodes().size
            RtLog.line("pepe sheet Remove token nodes=$sheetRows")
            check(sheetRows > 0, "Remove token not in More sheet")
            tap("Remove token", scroll = true)
            sleep(1_600); unlockIfNeeded()
            shot("batch11-63-pepe-remove-confirm.png"); dump("retry2-pepe-confirm")
            // Confirm dialog is sheet-rooted too: query across
            // roots, exact-text nodes only.
            for (label in listOf("Remove", "Confirm", "Yes")) {
                val n = rule.onAllNodesWithText(label).fetchSemanticsNodes().size
                RtLog.line("pepe confirm candidate $label nodes=$n")
                if (n > 0) { runCatching { tap(label) }; break }
            }
            sleep(2_500); unlockIfNeeded()
            shot("batch11-64-pepe-removed.png"); dump("retry2-pepe-removed")
            val r = addToken("Ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "pepe5")
            check(r == "added", "re-add after remove said $r")
            "PEPE removed via More sheet, re-added"
        }
        leg("retry2-receive-btc-sol-copy") {
            nav("More"); tap("Receive", scroll = true)
            sleep(4_000); unlockIfNeeded()
            val results = mutableListOf<String>()
            for ((asset, expect) in listOf(
                "receive-asset-nonevm-btc" to "btc",
                "receive-asset-nonevm-sol" to "sol",
            )) {
                rule.onNodeWithTag("receive-asset-selector-row").performScrollTo().performClick()
                sleep(1_600); unlockIfNeeded()
                // Sheet LazyColumn is a separate root; swipe on
                // the sheet node itself, not the main root.
                // DU5 pattern: scrollToNode on each scrollable
                // (sheet LazyColumn is one of them).
                val scrollables = rule.onAllNodes(hasScrollAction())
                    .fetchSemanticsNodes().size
                RtLog.line("receive selector scrollables=$scrollables")
                for (i in 0 until scrollables) {
                    runCatching {
                        rule.onAllNodes(hasScrollAction())[i]
                            .performScrollToNode(hasTestTag(asset))
                    }
                    sleep(600); unlockIfNeeded()
                    if (tagPrefix(asset).isNotEmpty()) break
                }
                repeat(20) {
                    if (tagPrefix(asset).isEmpty()) {
                        runCatching {
                            rule.onNodeWithTag("receive-selector-sheet")
                                .performTouchInput {
                                    swipeUp(startY = height * 0.85f, endY = height * 0.25f)
                                }
                        }
                        sleep(600); unlockIfNeeded()
                    }
                }
                check(tagPrefix(asset).isNotEmpty(), "$asset not reachable in selector")
                rule.onNodeWithTag(asset).performScrollTo().performClick()
                sleep(2_500); unlockIfNeeded()
                shot("batch11-65-receive-$expect.png"); dump("retry2-receive-$expect")
                rule.onNodeWithTag("receive-copy").performScrollTo().performClick()
                sleep(900); unlockIfNeeded()
                val clip = clipText() ?: ""
                val kind = when {
                    clip.startsWith("bc1") -> "btc-bech32"
                    Regex("""^[1-9A-HJ-NP-Za-km-z]{32,44}$""").matches(clip) -> "base58"
                    else -> "other(len=${clip.length},head=${clip.take(6)})"
                }
                check(clip.length >= 26, "clipboard too short for $asset")
                check(!clipSensitive(), "public address wrongly sensitive for $asset")
                results += "$asset->$kind"
            }
            "non-EVM receive copies: $results"
        }
        backKey(); sleep(600)
        runCatching { nav("Home") }
        finish("batch11-retry2")
    }
}

/** Phase 2d: Browser DApp inside proof — capture EVERY
 * compose root (WebView sheet is not the largest root, so
 * run1's shot showed the list behind it). */
@OptIn(ExperimentalTestApi::class)
class Batch11BrowserInsideTest : Batch11Base() {
    @Test fun uniswapInsideRoots() {
        RtLog.line("== batch11 browser inside ==")
        armAutoLock()
        leg("uniswap-inside-all-roots") {
            nav("Browser"); sleep(2_500); unlockIfNeeded()
            rule.onNodeWithText("Uniswap").performScrollTo().performClick()
            sleep(9_000); unlockIfNeeded()
            val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            RtLog.line("inside roots=${roots.size} bounds=" +
                roots.map { it.boundsInWindow.toString() })
            for (i in roots.indices) {
                runCatching {
                    val bitmap = rule.onAllNodes(isRoot())[i]
                        .captureToImage().asAndroidBitmap()
                    val dir = InstrumentationRegistry.getInstrumentation()
                        .targetContext.getExternalFilesDir(null)
                    FileOutputStream(File(dir, "batch11-66-uniswap-root$i.png")).use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    RtLog.line("SHOT batch11-66-uniswap-root$i.png ${bitmap.width}x${bitmap.height}")
                }.onFailure {
                    RtLog.line("root$i capture fail ${it.javaClass.simpleName}")
                }
            }
            val texts = mutableListOf<String>()
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
                n.children.forEach(::walk)
            }
            roots.forEach { runCatching { walk(it) } }
            RtLog.line("inside all-root texts=" + texts.joinToString(" | ").take(900))
            check(roots.size >= 2 || texts.any { it.contains("uniswap", true) },
                "no DApp sheet root; roots=${roots.size} texts=${texts.take(15)}")
            // Sheet is a pre-open review; Open in wallet goes
            // to the actual in-wallet WebView.
            var opened = false
            if (rule.onAllNodesWithText("Open in wallet").fetchSemanticsNodes().isNotEmpty()) {
                tap("Open in wallet")
                sleep(10_000); unlockIfNeeded()
                opened = true
                val roots2 = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
                RtLog.line("webview roots=${roots2.size} bounds=" +
                    roots2.map { it.boundsInWindow.toString() })
                for (i in roots2.indices) {
                    runCatching {
                        val bitmap = rule.onAllNodes(isRoot())[i]
                            .captureToImage().asAndroidBitmap()
                        val dir = InstrumentationRegistry.getInstrumentation()
                            .targetContext.getExternalFilesDir(null)
                        FileOutputStream(File(dir, "batch11-67-uniswap-webview-root$i.png")).use {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        RtLog.line("SHOT batch11-67-uniswap-webview-root$i.png ${bitmap.width}x${bitmap.height}")
                    }.onFailure {
                        RtLog.line("webview root$i capture fail ${it.javaClass.simpleName}")
                    }
                }
                val texts2 = mutableListOf<String>()
                roots2.forEach { runCatching { walk(it) } }
                // walk appends to texts; log the tail delta size
                RtLog.line("webview all-root texts tail=" +
                    texts.takeLast(20).joinToString(" | ").take(900))
            }
            "DApp sheet root present roots=${roots.size} openedInWallet=$opened"
        }
        backKey(); sleep(1_000)
        runCatching { nav("Home") }
        finish("batch11-browser-inside")
    }
}
