package com.bawa.wallet.ui

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import kotlin.random.Random

/** BATCH14 Worker D LIVE EVERYTHING (17 Dec 2026): drive
 * each section, unusual buttons/paths, seeded-random +
 * garbage inputs, back/rotation; offline + large-font are
 * separate classes run under adb-set conditions. Test code
 * only; no main source, no strings, frozen four untouched.
 * Never confirms send/swap/revoke/transfer; never reveals
 * phrase. Public test wallet only. */
@OptIn(ExperimentalTestApi::class)
abstract class Batch14Base : Batch11Base() {
    val rng = Random(14)
    fun gibberish(n: Int = 10): String =
        (1..n).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rng.nextInt(36)] }.joinToString("")

    /** Bottom-nav by testTag: text tap missed Browser
     * from Swap keypad state in run d1 (stayed on Swap,
     * then ComposeNotIdle hang in scrollTo). */
    fun navT(label: String) {
        // Hide soft keyboard: it lifts the nav bar and the
        // tap lands on the keyboard (networks-garbage leg).
        runCatching {
            val imm = rule.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(rule.activity.window.decorView.windowToken, 0)
        }
        sleep(600)
        if (allTexts().isEmpty()) {
            // Back at tab root finished the activity
            // (receive leg end -> scan cascade, batch13).
            // Relaunch MainActivity explicitly; recreate()
            // cannot revive a finished activity.
            runCatching {
                val ctx = InstrumentationRegistry.getInstrumentation().targetContext
                ctx.startActivity(
                    android.content.Intent(ctx, com.bawa.wallet.MainActivity::class.java)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            sleep(3_500); unlockIfNeeded()
            RtLog.line("navT relaunch texts=" + allTexts().take(6))
        }
        unlockIfNeeded()
        repeat(3) {
            if (tagCount("nav-home") == 0) { backKey(); sleep(600) }
        }
        val tag = "nav-" + label.lowercase()
        check(tagCount(tag) > 0, "$tag missing; texts=${allTexts().take(12)}")
        // Real coordinate tap (semantics click from Swap
        // keypad state did not navigate, runs d1/e1/f1).
        val b = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes()[0].boundsInWindow
        RtLog.line("navT $label bounds=$b")
        // Largest root: toast adds a small second root and
        // onRoot() touch injection then fails (part2/1).
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val idx = roots.indices.maxByOrNull {
            roots[it].boundsInWindow.width * roots[it].boundsInWindow.height
        } ?: 0
        rule.onAllNodes(isRoot())[idx].performTouchInput { click(Offset(b.center.x, b.center.y)) }
        sleep(1_200); unlockIfNeeded()
        // Batch13: marker must be above the fold (More
        // root shows Receive/Scan/...; Settings is below
        // fold and uncomposed, so it false-triggered the
        // fallback click on the already-selected tab).
        // After Receive (pushed from More) the
        // coordinate tap on nav-more landed/stayed on Home
        // and every later More leg cascaded (scan..about).
        // Verify arrival by screen marker; fall back to the
        // semantics click on the nav node itself.
        val marker = when (label) {
            "More" -> "Scan"; "Home" -> "Deposit"
            "Browser" -> "Search apps"; else -> label
        }
        if (!has(marker) && tagCount(tag) > 0) {
            RtLog.line("navT $label marker $marker absent, semantics-click fallback")
            runCatching { rule.onAllNodes(hasTestTag(tag))[0].performClick() }
            sleep(1_200); unlockIfNeeded()
        }
        RtLog.line("navT $label after texts=" + allTexts().take(6))
    }

    fun tapTag(tag: String, scroll: Boolean = true): Boolean {
        unlockIfNeeded()
        if (tagCount(tag) == 0) return false
        val node = rule.onAllNodes(hasTestTag(tag))[0]
        if (scroll) runCatching { node.performScrollTo() }
        node.performClick(); sleep(1_300); unlockIfNeeded(); return true
    }

    fun tapTextOpt(label: String, scroll: Boolean = true): Boolean {
        unlockIfNeeded()
        val nodes = rule.onAllNodesWithText(label)
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        // Lowest node above bottom nav wins for rows; nav
        // labels themselves go through nav().
        val list = nodes.fetchSemanticsNodes()
        val idx = list.indices.maxByOrNull { list[it].boundsInWindow.top } ?: 0
        if (scroll) runCatching { nodes[idx].performScrollTo() }
        runCatching { nodes[idx].performClick() }.onFailure { return false }
        sleep(1_300); unlockIfNeeded(); return true
    }

    fun typeFirst(text: String): Boolean {
        val fields = rule.onAllNodes(hasSetTextAction())
        if (fields.fetchSemanticsNodes().isEmpty()) return false
        runCatching { fields[0].performScrollTo() }
        runCatching { fields[0].performClick() }
        runCatching { fields[0].performTextClearance() }
        fields[0].performTextInput(text); sleep(900); unlockIfNeeded(); return true
    }

    fun typeTag(tag: String, text: String): Boolean {
        if (tagCount(tag) == 0) return false
        val node = rule.onAllNodes(hasTestTag(tag))[0]
        runCatching { node.performScrollTo() }
        runCatching { node.performClick() }
        runCatching { node.performTextClearance() }
        node.performTextInput(text); sleep(900); unlockIfNeeded(); return true
    }

    fun scrollDown(times: Int = 3) {
        repeat(times) {
            runCatching {
                largestRoot().performTouchInput {
                    swipeUp(startY = height * 0.80f, endY = height * 0.30f)
                }
            }
            sleep(600); unlockIfNeeded()
        }
    }

    fun scrollUp(times: Int = 3) {
        repeat(times) {
            runCatching {
                largestRoot().performTouchInput {
                    swipeDown(startY = height * 0.35f, endY = height * 0.82f)
                }
            }
            sleep(600); unlockIfNeeded()
        }
    }

    /** Back until bottom nav composes (max 5), return backs used. */
    fun backToNav(): Int {
        var backs = 0
        repeat(5) {
            if (tagCount("nav-home") > 0) return backs
            backKey(); backs++
        }
        return backs
    }

    /** part=1|2 instrumentation arg splits the tour so a
     * parallel worker install cannot kill a 10-min run;
     * part 0 legs always run. Default: all. */
    fun legP(part: Int, name: String, block: () -> String) {
        val want = InstrumentationRegistry.getArguments().getString("part")
        if (want != null && part != 0 && want != part.toString()) {
            RtLog.line("SKIP(part=$want) $name"); return
        }
        leg(name, block)
    }

    /** First-send/swap scam gate (B17): tick + confirm.
     * Safety gate intact; this is the user path past it. */
    fun acceptScamGate(): Boolean {
        if (tagCount("scam-gate-checkbox") == 0) return false
        shot("batch14-scam-gate.png"); dump("scam-gate")
        tapTag("scam-gate-checkbox")
        tapTag("scam-gate-confirm")
        sleep(2_000); unlockIfNeeded()
        return tagCount("scam-gate-checkbox") == 0
    }

    fun largestRoot(): androidx.compose.ui.test.SemanticsNodeInteraction {
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val idx = roots.indices.maxByOrNull {
            roots[it].boundsInWindow.width * roots[it].boundsInWindow.height
        } ?: 0
        return rule.onAllNodes(isRoot())[idx]
    }

    fun dumpRoots(tag: String) {
        val roots = runCatching { rule.onAllNodes(isRoot()).fetchSemanticsNodes() }.getOrDefault(emptyList())
        RtLog.line("ROOTS[$tag] count=${roots.size}")
        roots.forEachIndexed { i, r ->
            val texts = mutableListOf<String>()
            fun walk(n: SemanticsNode) {
                n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
                n.children.forEach(::walk)
            }
            walk(r)
            RtLog.line("ROOT[$tag/$i] bounds=${r.boundsInWindow} texts=" + texts.joinToString(" | ").take(700))
        }
    }

    fun clean(tag: String) {
        check(noRawError(), "raw error visible at $tag: ${allTexts().take(20)}")
        // C2: wording allowed only on More + its screen.
        check(tag == "more" || !has("additional feature"), "extras wording at $tag")
    }
}

@OptIn(ExperimentalTestApi::class)
class Batch14LiveTourTest : Batch14Base() {
    @Test fun liveEverything() {
        RtLog.reset(); armAutoLock()
        legP(0, "setup-home") {
            sleep(2_500); unlockIfNeeded()
            if (has("Create new wallet")) {
                // Fresh state (parallel worker pm-clear):
                // import public test mnemonic, batch11 path.
                RtLog.line("fresh welcome; importing test wallet")
                tap("Import recovery phrase")
                check(poll(10_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }, "phrase field missing")
                rule.onNode(hasSetTextAction()).performTextInput(List(23) { "abandon" }.joinToString(" ") + " art")
                tap("Continue")
                check(poll(10_000) { has("Create wallet") }, "password step missing")
                val f = rule.onAllNodes(hasSetTextAction())
                f[0].performTextInput("test-password-1")
                f[1].performTextInput("test-password-1")
                tap("Create wallet")
                check(poll(15_000) { tagCount("ready-skip") > 0 }, "ready step missing")
                rule.onNodeWithTag("ready-skip").performClick()
                armAutoLock()
            }
            check(poll(25_000) { tagCount("home-balance-label") > 0 }, "home not reached ${allTexts().take(12)}")
            sleep(6_000); unlockIfNeeded()
            shot("batch14-00-home.png"); dump("home")
            clean("home")
            "home ${metrics("home")} prices=" + allTexts().filter { it.contains("$") }.take(4)
        }
        legP(1, "rapid-tab-switching") {
            // Unusual: double-taps + fast cycling every tab.
            for (tag in listOf("nav-send", "nav-swap", "nav-browser", "nav-more", "nav-home")) {
                check(tagCount(tag) > 0, "$tag missing")
                rule.onAllNodes(hasTestTag(tag))[0].performClick(); sleep(250)
                runCatching { rule.onAllNodes(hasTestTag(tag))[0].performClick() }
                sleep(900); unlockIfNeeded(); clean(tag)
            }
            repeat(2) { for (l in listOf("Send", "Swap", "Browser", "More", "Home")) nav(l) }
            shot("batch14-01-after-rapid-tabs.png"); dump("rapid-tabs")
            check(tagCount("home-balance-label") > 0, "not home after rapid tabs")
            "5 tabs x double-tap + 2 fast cycles, home intact"
        }
        legP(1, "home-scroll-and-segments") {
            scrollDown(6); shot("batch14-02-home-scrolled.png"); dump("home-scrolled")
            scrollUp(6); sleep(1_500); unlockIfNeeded()
            // Assets/NFTs segment if labelled so.
            val seg = listOf("NFTs", "Collectibles").firstOrNull { has(it) }
            var segNote = "no segment label"
            if (seg != null) {
                val nodes = rule.onAllNodesWithText(seg).fetchSemanticsNodes()
                val idx = nodes.indices.filter { nodes[it].boundsInWindow.top < 700 }
                    .minByOrNull { nodes[it].boundsInWindow.top }
                if (idx != null) {
                    rule.onAllNodesWithText(seg)[idx].performClick(); sleep(4_000); unlockIfNeeded()
                    shot("batch14-03-home-nft-segment.png"); dump("home-nft-segment"); clean("nft-segment")
                    if (has("Tokens")) tapTextOpt("Tokens", scroll = false)
                    sleep(2_000); unlockIfNeeded(); segNote = "$seg segment driven + back to Tokens"
                }
            }
            navT("Home"); clean("home-segments")
            segNote
        }
        legP(1, "home-search-garbage") {
            navT("Home"); sleep(600)
            check(tapTag("global-search-entry", scroll = false), "search entry missing")
            val q = "zz" + gibberish(8)
            check(typeTag("global-search-field", q) || typeFirst(q), "search field missing")
            sleep(2_500); unlockIfNeeded()
            shot("batch14-04-search-garbage.png"); dump("search-garbage"); clean("search-garbage")
            // Unicode/emoji + very long query must not crash.
            typeFirst("🚀💸 " + "x".repeat(300)); sleep(2_000); unlockIfNeeded()
            shot("batch14-05-search-long-unicode.png"); dump("search-long"); clean("search-long")
            backKey(); sleep(800); backToNav(); navT("Home")
            "garbage+unicode+300char queries clean, back to Home"
        }
        legP(1, "add-token-garbage") {
            navT("Home"); sleep(600)
            check(tapTag("home-add-token", scroll = false), "add-token entry missing")
            shot("batch14-06-add-token.png"); dump("add-token")
            val bad = listOf("not-an-address!!!", "0x123", "'; DROP TABLE--", "🚀".repeat(20))
            for (b in bad) {
                typeTag("addtoken-contract", b)
                tapTag("addtoken-fetch")
                sleep(3_000); unlockIfNeeded()
                clean("add-token-garbage")
                RtLog.line("addtoken garbage '${b.take(18)}' texts=" + allTexts().take(14))
            }
            shot("batch14-07-add-token-garbage.png"); dump("add-token-garbage")
            backKey(); backToNav(); navT("Home")
            "4 garbage contracts refused cleanly, no raw error"
        }
        legP(1, "token-detail-unusual") {
            check(openViaSearch("ETH", "Ethereum"), "ETH row missing")
            sleep(6_000); unlockIfNeeded()
            shot("batch14-08-eth-detail.png"); dump("eth-detail"); clean("eth-detail")
            // Rapid range switching + chart scrub.
            for (r in listOf("7D", "30D", "24H", "7D", "24H")) {
                if (has(r)) { runCatching { rule.onAllNodesWithText(r)[0].performClick() }; sleep(700) }
            }
            sleep(3_000); unlockIfNeeded()
            runCatching {
                rule.onRoot().performTouchInput {
                    swipeLeft(startX = width * 0.8f, endX = width * 0.2f)
                }
            }
            sleep(1_200); unlockIfNeeded()
            shot("batch14-09-eth-scrub.png"); dump("eth-scrub")
            scrollDown(4); shot("batch14-10-eth-scroll.png"); dump("eth-scroll"); clean("eth-scroll")
            scrollUp(4)
            "rapid ranges + scrub + scroll, chart-plot=${tagCount("chart-plot")}"
        }
        legP(1, "rotation-home-and-detail") {
            // Currently on ETH detail (or home if leg above moved).
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            sleep(2_500); unlockIfNeeded()
            shot("batch14-11-landscape-detail.png"); dump("landscape-detail")
            val mLand = metrics("landscape")
            clean("landscape")
            check(allTexts().isNotEmpty(), "blank in landscape")
            backKey(); sleep(1_000)
            shot("batch14-12-landscape-back.png"); dump("landscape-back")
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            sleep(2_500); unlockIfNeeded()
            shot("batch14-13-portrait-restored.png"); dump("portrait")
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            backToNav(); navT("Home")
            check(tagCount("home-balance-label") > 0, "home lost after rotation")
            "landscape $mLand -> back -> portrait, home intact"
        }
        legP(2, "send-garbage-inputs") {
            navT("Send"); sleep(2_000); unlockIfNeeded()
            shot("batch14-14-send.png"); dump("send"); clean("send")
            val gate = acceptScamGate()
            RtLog.line("send scam-gate accepted=$gate")
            shot("batch14-14b-send-form.png"); dump("send-form"); clean("send-form")
            val inputs = listOf(
                "garbage-" + gibberish(6), "0x1234", "vitalik.eth",
                "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
                "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq",
            )
            var typed = 0
            for (inp in inputs) {
                if (typeFirst(inp)) { typed++; sleep(1_500); unlockIfNeeded(); clean("send-input") }
                RtLog.line("send recipient '${inp.take(20)}' texts=" + allTexts().take(16))
            }
            shot("batch14-15-send-inputs.png"); dump("send-inputs")
            // Amount keypad / field: huge, zero, many decimals.
            for (amt in listOf("999999999", "0", "0.000000000000000001", "1.2.3")) {
                val fields = rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
                if (fields.size > 1) {
                    runCatching {
                        rule.onAllNodes(hasSetTextAction())[1].performClick()
                        rule.onAllNodes(hasSetTextAction())[1].performTextClearance()
                        rule.onAllNodes(hasSetTextAction())[1].performTextInput(amt)
                    }
                    sleep(1_200); unlockIfNeeded(); clean("send-amount")
                } else {
                    // Keypad digits.
                    for (ch in amt.filter { it.isDigit() }.take(6)) tapTextOpt(ch.toString(), scroll = false)
                    sleep(800); unlockIfNeeded()
                }
                RtLog.line("send amount $amt texts=" + allTexts().take(16))
            }
            shot("batch14-16-send-amounts.png"); dump("send-amounts")
            // NEVER confirm. Tab root: Back would exit app.
            backToNav(); navT("Home")
            check(typed >= 3, "recipient field not typed ($typed); texts=${allTexts().take(16)}")
            "gate=$gate typed $typed recipients incl garbage/ENS/BTC-on-EVM, huge/zero/tiny amounts, no confirm, clean"
        }
        legP(2, "swap-unusual") {
            navT("Swap"); sleep(3_000); unlockIfNeeded()
            shot("batch14-17-swap.png"); dump("swap"); clean("swap")
            val gate = acceptScamGate()
            RtLog.line("swap scam-gate accepted=$gate")
            shot("batch14-17b-swap-form.png"); dump("swap-form"); clean("swap-form")
            // Flip twice, percent chips, huge amount.
            val flip1 = tapTag("swap-flip", scroll = false)
            sleep(1_500); unlockIfNeeded()
            shot("batch14-18-swap-flipped.png"); dump("swap-flipped")
            tapTag("swap-flip", scroll = false); sleep(1_500); unlockIfNeeded()
            for (p in listOf("25%", "50%", "MAX", "100%")) if (has(p)) tapTextOpt(p, scroll = false)
            typeFirst("999999"); sleep(3_000); unlockIfNeeded()
            shot("batch14-19-swap-huge.png"); dump("swap-huge"); clean("swap-huge")
            typeFirst("0"); sleep(2_000); unlockIfNeeded()
            // Slippage custom garbage if reachable.
            var slip = "no slippage row"
            if (tapTag("swap-slippage-row")) {
                sleep(1_500); unlockIfNeeded()
                shot("batch14-20-swap-slippage.png"); dump("swap-slippage")
                dumpRoots("slippage")
                RtLog.line("slippage sheet custom=${tagCount("swap-slippage-custom-field")} auto=${tagCount("swap-slippage-auto")}")
                if (typeTag("swap-slippage-custom-field", "999")) {
                    sleep(1_000); unlockIfNeeded()
                    tapTag("swap-slippage-custom-apply")
                    sleep(1_500); unlockIfNeeded(); clean("slippage")
                    slip = "custom 999 applied/refused, sheetClosed=${tagCount("swap-slippage-custom-field") == 0}"
                }
                // Close sheet via Auto choice; Back at tab
                // root exits the activity (run d1/e1 hang).
                if (tagCount("swap-slippage-auto") > 0) {
                    tapTag("swap-slippage-auto"); sleep(1_200); unlockIfNeeded()
                    slip += " closed-via-auto"
                }
            }
            backToNav(); navT("Home")
            "gate=$gate flip=$flip1 x2, percents, huge/zero amount, $slip; no confirm"
        }
        legP(2, "browser-unusual") {
            navT("Browser"); sleep(3_500); unlockIfNeeded()
            shot("batch14-21-browser.png"); dump("browser"); clean("browser")
            val q = "zz" + gibberish(8)
            typeFirst(q); sleep(2_000); unlockIfNeeded()
            shot("batch14-22-browser-search-garbage.png"); dump("browser-garbage"); clean("browser-garbage")
            // Clear search (field clearance or Clear search).
            if (!tapTextOpt("Clear search", scroll = false)) typeFirst("")
            sleep(1_500); unlockIfNeeded()
            scrollDown(5); shot("batch14-23-browser-scrolled.png"); dump("browser-scrolled")
            scrollUp(5)
            // Learn search garbage.
            var learnNote = "learn not reached"
            scrollDown(2)
            sleep(3_000); unlockIfNeeded()
            if (tagCount("learn-search-btn") > 0) {
                tapTag("learn-search-btn"); sleep(1_500); unlockIfNeeded()
                typeFirst(q); sleep(2_000); unlockIfNeeded()
                shot("batch14-24-learn-search-garbage.png"); dump("learn-garbage"); clean("learn-garbage")
                learnNote = "learn garbage search clean"
                backKey(); sleep(800)
            }
            backToNav(); navT("Home")
            "browser garbage search + scroll; $learnNote"
        }
        legP(2, "more-every-row") {
            navT("More"); sleep(1_500); unlockIfNeeded()
            shot("batch14-25-more.png"); dump("more"); clean("more")
            check(has("NFTs") && has("Settings") && has("About"), "More rows missing ${allTexts().take(20)}")
            scrollDown(2); shot("batch14-26-more-scrolled.png"); dump("more-scrolled"); scrollUp(2)
            "More rows present incl About, scroll clean"
        }
        legP(2, "receive-unusual") {
            navT("More"); check(tapTag("more-receive"), "receive row missing")
            sleep(3_500); unlockIfNeeded()
            shot("batch14-27-receive.png"); dump("receive"); clean("receive")
            // Set-amount garbage then valid.
            var amtNote = "no set-amount"
            if (tapTag("receive-set-amount")) {
                sleep(1_200); unlockIfNeeded()
                for (amt in listOf("-5", "abc", "0", "1.5")) {
                    typeTag("receive-amount", amt) || typeFirst(amt)
                    sleep(1_200); unlockIfNeeded(); clean("receive-amount")
                    RtLog.line("receive amount $amt errNodes=${tagCount("receive-amount-error")} texts=" + allTexts().take(14))
                }
                shot("batch14-28-receive-amount.png"); dump("receive-amount")
                amtNote = "amounts -5/abc/0/1.5 driven"
                backKey(); sleep(800); unlockIfNeeded()
            }
            // Selector search garbage (batch12 search).
            var selNote = "selector not opened"
            if (tapTag("receive-asset-selector-row")) {
                sleep(1_500); unlockIfNeeded()
                shot("batch14-29-receive-selector.png"); dump("receive-selector")
                if (typeFirst("zz" + gibberish(6))) {
                    sleep(1_800); unlockIfNeeded()
                    shot("batch14-30-receive-selector-garbage.png"); dump("receive-selector-garbage")
                    clean("receive-selector-garbage")
                    selNote = "selector garbage search emptyNodes=${tagCount("receive-selector-search-empty")}"
                    typeFirst(""); sleep(1_000)
                }
                backKey(); sleep(800); unlockIfNeeded()
            }
            // Copy + QR enlarge tap.
            var copyNote = "no copy"
            if (tapTag("receive-copy")) {
                val clip = clipText() ?: ""
                copyNote = "copy len=${clip.length} sensitive=${clipSensitive()}"
                check(clip.length >= 26, "receive copy too short")
            }
            if (tagCount("receive-qr-inspect") > 0) {
                tapTag("receive-qr-inspect"); sleep(1_500); unlockIfNeeded()
                shot("batch14-31-receive-qr-enlarged.png"); dump("receive-qr")
                backKey(); sleep(800); unlockIfNeeded()
            }
            backToNav(); navT("More")
            "$amtNote; $selNote; $copyNote"
        }
        legP(2, "scan-manual-garbage") {
            navT("More"); check(tapTag("more-scan"), "scan row missing")
            sleep(2_500); unlockIfNeeded()
            shot("batch14-32-scan.png"); dump("scan"); clean("scan")
            val codes = listOf(
                "wc:abc@2?relay-protocol=irn&symKey=deadbeef",
                "https://example.com/evil",
                "garbage-" + gibberish(8),
                "ethereum:0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045@1?value=999999999999999999999",
            )
            for (c in codes) {
                val typed = typeTag("scan-manual", c) || typeFirst(c)
                if (!typed) { RtLog.line("scan manual field absent"); break }
                tapTextOpt("Use pasted value", scroll = false)
                sleep(2_000); unlockIfNeeded(); clean("scan-code")
                RtLog.line("scan '${c.take(24)}' texts=" + allTexts().take(16))
                shot("batch14-33-scan-code.png")
                // Valid ethereum: may land on Send locked; back out.
                if (has("Start manual send") || has("Recipient")) {
                    backKey(); sleep(1_000); unlockIfNeeded()
                    if (tagCount("scan-manual") == 0 && tagCount("nav-home") == 0) backKey()
                    sleep(800); unlockIfNeeded()
                    if (tagCount("scan-manual") == 0) break
                }
            }
            dump("scan-final"); backToNav(); navT("More")
            "wc:/https/garbage/ethereum-huge-value manual codes driven, clean, no send"
        }
        legP(3, "activity-unusual") {
            navT("More"); check(tapTag("more-activity"), "activity row missing")
            sleep(4_000); unlockIfNeeded()
            shot("batch14-34-activity.png"); dump("activity"); clean("activity")
            scrollDown(4); shot("batch14-35-activity-scrolled.png"); dump("activity-scrolled"); scrollUp(4)
            var note = "scroll only"
            if (tapTextOpt("Filters", scroll = false)) {
                sleep(1_500); unlockIfNeeded()
                shot("batch14-36-activity-filters.png"); dump("activity-filters"); clean("activity-filters")
                note = "filters opened"
                backKey(); sleep(800); unlockIfNeeded()
            }
            if (has("Export")) {
                tapTextOpt("Export", scroll = false); sleep(1_500); unlockIfNeeded()
                shot("batch14-37-activity-export.png"); dump("activity-export"); clean("activity-export")
                note += " + export sheet (not confirmed)"
                backKey(); sleep(800); unlockIfNeeded()
            }
            // Search field garbage if present.
            if (rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()) {
                typeFirst("zz" + gibberish(6)); sleep(2_000); unlockIfNeeded()
                shot("batch14-38-activity-search-garbage.png"); dump("activity-garbage"); clean("activity-garbage")
                note += " + garbage search"
            }
            backToNav(); navT("More")
            note
        }
        legP(3, "nfts-unusual") {
            navT("More"); check(tapTag("more-nfts"), "nfts row missing")
            sleep(8_000); unlockIfNeeded()
            shot("batch14-39-nfts.png"); dump("nfts"); clean("nfts")
            var note = "grid=${tagCount("nft-unified-grid")}"
            if (rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()) {
                typeFirst("zz" + gibberish(6)); sleep(2_500); unlockIfNeeded()
                shot("batch14-40-nfts-search-garbage.png"); dump("nfts-garbage"); clean("nfts-garbage")
                note += " garbage-search"
                typeFirst(""); sleep(1_500); unlockIfNeeded()
            }
            for (seg in listOf("Hidden", "Suspected spam", "Spam")) {
                if (has(seg)) {
                    tapTextOpt(seg, scroll = false); sleep(2_000); unlockIfNeeded()
                    shot("batch14-41-nfts-$seg.png"); dump("nfts-$seg"); clean("nfts-$seg")
                    note += " $seg-segment"
                    break
                }
            }
            scrollDown(3); scrollUp(3)
            backKey(); sleep(1_200); unlockIfNeeded()
            val backToMore = has("Settings") && has("NFTs")
            shot("batch14-42-nfts-back.png"); dump("nfts-back")
            backToNav(); navT("More")
            "$note backToMore=$backToMore"
        }
        legP(3, "positions-unusual") {
            navT("More"); check(tapTag("more-positions"), "positions row missing")
            sleep(6_000); unlockIfNeeded()
            shot("batch14-43-positions.png"); dump("positions"); clean("positions")
            scrollDown(5); shot("batch14-44-positions-scrolled.png"); dump("positions-scrolled")
            clean("positions-scrolled"); scrollUp(5)
            backToNav(); navT("More")
            "positions screen=${tagCount("positions-screen")} scroll clean, no claim/exit tapped"
        }
        legP(3, "accounts-unusual") {
            navT("More"); check(tapTag("more-accounts"), "accounts row missing")
            sleep(3_500); unlockIfNeeded()
            shot("batch14-45-accounts.png"); dump("accounts"); clean("accounts")
            var note = "rows=" + tagPrefix("account-row-")
            if (rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()) {
                typeFirst("zz" + gibberish(6)); sleep(1_800); unlockIfNeeded()
                shot("batch14-46-accounts-search-garbage.png"); dump("accounts-garbage"); clean("accounts-garbage")
                note += " garbage-search empty=${tagCount("accounts-search-empty")}"
                typeFirst(""); sleep(1_200); unlockIfNeeded()
            }
            // Watch invalid address.
            if (tagCount("accounts-watch-toggle") > 0) tapTag("accounts-watch-toggle")
            scrollDown(3)
            if (has("Add watch address")) {
                tapTextOpt("Add watch address"); sleep(1_500); unlockIfNeeded()
                typeTag("watch-address", "not-an-address-" + gibberish(4))
                sleep(1_200); unlockIfNeeded()
                shot("batch14-47-watch-invalid.png"); dump("watch-invalid"); clean("watch-invalid")
                note += " watch-invalid driven"
                backKey(); sleep(800); unlockIfNeeded()
            }
            runCatching { rule.onAllNodes(hasTestTag("accounts-close"))[0].performClick() }
            sleep(800); backToNav(); navT("More")
            note
        }
        legP(3, "contacts-unusual") {
            navT("More"); check(tapTag("more-contacts"), "contacts row missing")
            sleep(2_500); unlockIfNeeded()
            shot("batch14-48-contacts.png"); dump("contacts"); clean("contacts")
            var note = "list only"
            if (has("Add contact")) {
                tapTextOpt("Add contact"); sleep(1_500); unlockIfNeeded()
                shot("batch14-49-contact-form.png"); dump("contact-form")
                typeTag("contact-name-field", "Batch14 " + gibberish(4))
                // Invalid address first.
                val addrFields = tagPrefix("contact-address-field-")
                if (addrFields.isNotEmpty()) typeTag(addrFields[0], "garbage-address")
                sleep(1_200); unlockIfNeeded(); clean("contact-invalid")
                shot("batch14-50-contact-invalid.png"); dump("contact-invalid")
                note = "invalid contact driven fields=$addrFields"
                backKey(); sleep(1_000); unlockIfNeeded()
                // Discard dialog if present: choose discard/cancel-ish, never save invalid.
                for (l in listOf("Discard", "Leave", "Cancel")) if (has(l)) { tapTextOpt(l, scroll = false); break }
                sleep(800); unlockIfNeeded()
            }
            backToNav(); navT("More")
            note
        }
        legP(3, "approvals-unusual") {
            navT("More"); check(tapTag("more-approvals"), "approvals row missing")
            sleep(8_000); unlockIfNeeded()
            shot("batch14-51-approvals.png"); dump("approvals"); clean("approvals")
            scrollDown(3); scrollUp(3)
            var note = "verdict=${tagCount("approvals-verdict")}"
            if (has("How this check works")) {
                tapTextOpt("How this check works"); sleep(1_500); unlockIfNeeded()
                shot("batch14-52-approvals-how.png"); dump("approvals-how"); clean("approvals-how")
                note += " how-sheet"
                backKey(); sleep(800); unlockIfNeeded()
            }
            if (has("Rescan")) {
                tapTextOpt("Rescan", scroll = false); sleep(5_000); unlockIfNeeded()
                shot("batch14-53-approvals-rescan.png"); dump("approvals-rescan"); clean("approvals-rescan")
                note += " rescan"
            }
            backToNav(); navT("More")
            "$note; no revoke tapped"
        }
        legP(3, "settings-every-sub") {
            navT("More"); check(tapTag("more-settings"), "settings row missing")
            sleep(2_000); unlockIfNeeded()
            shot("batch14-54-settings-hub.png"); dump("settings-hub"); clean("settings-hub")
            val subs = listOf(
                "settings-hub-identity", "settings-hub-security",
                "settings-hub-appearance", "settings-hub-currency",
                "settings-hub-networks", "settings-hub-advanced",
            )
            val visited = mutableListOf<String>()
            for (sub in subs) {
                // Re-enter hub each time (sub Back may land More).
                if (tagCount(sub) == 0) {
                    backToNav(); navT("More"); tapTag("more-settings"); sleep(1_500); unlockIfNeeded()
                }
                if (tagCount(sub) == 0) { RtLog.line("settings sub $sub absent"); continue }
                tapTag(sub); sleep(2_500); unlockIfNeeded()
                val name = sub.removePrefix("settings-hub-")
                shot("batch14-55-settings-$name.png"); dump("settings-$name"); clean("settings-$name")
                scrollDown(3); shot("batch14-56-settings-$name-scroll.png"); scrollUp(3)
                visited += name
                backKey(); sleep(1_200); unlockIfNeeded()
            }
            backToNav(); navT("More")
            "visited=$visited (no phrase reveal, no toggles flipped)"
        }
        legP(3, "settings-networks-garbage") {
            navT("More"); tapTag("more-settings"); sleep(1_500); unlockIfNeeded()
            check(tapTag("settings-hub-networks"), "networks sub missing")
            sleep(2_000); unlockIfNeeded()
            if (tagCount("net-name") > 0) {
                typeTag("net-name", "Batch14 " + gibberish(4))
                typeTag("net-chain-id", "abc-999999999999999999")
                typeTag("net-rpc", "not a url :::")
                typeTag("net-symbol", "TOOLONGSYMBOL123")
                shot("batch14-57-networks-garbage.png"); dump("networks-garbage")
                if (tagCount("net-add") > 0) {
                    tapTag("net-add"); sleep(4_000); unlockIfNeeded()
                    shot("batch14-58-networks-garbage-result.png"); dump("networks-garbage-result")
                    clean("networks-garbage")
                }
            }
            backToNav(); navT("More")
            "garbage chain-id/RPC/symbol refused cleanly (or form absent)"
        }
        legP(3, "about-unusual") {
            navT("More"); check(tapTag("more-about"), "about row missing")
            sleep(2_500); unlockIfNeeded()
            shot("batch14-59-about.png"); dump("about"); clean("about")
            check(tagCount("about-screen") > 0 || has("About"), "about screen missing")
            check(!has("Discord") && !has("Translators"), "Discord/Translators on About")
            scrollDown(4); shot("batch14-60-about-scrolled.png"); dump("about-scrolled"); scrollUp(4)
            backKey(); sleep(1_200); unlockIfNeeded()
            val backToMore = has("Settings") && has("NFTs")
            backToNav(); navT("Home")
            "about clean, no Discord/Translators, backToMore=$backToMore"
        }
        legP(4, "back-at-tab-roots") {
            // Unusual: Back at each tab root must not crash /
            // strand on blank. (May exit to launcher on Home;
            // instrumentation activity relaunch is not assumed,
            // so only non-Home roots + record outcome.)
            val outcomes = mutableListOf<String>()
            for (tab in listOf("Send", "Swap", "Browser", "More")) {
                navT(tab); sleep(800)
                backKey(); sleep(1_200)
                val alive = runCatching { allTexts() }.getOrDefault(emptyList())
                outcomes += "$tab->texts=${alive.take(4)} nav=${tagCount("nav-home")}"
                if (alive.isEmpty()) {
                    // Standard Android: Back at tab root
                    // exits. Record and stop; recreate()
                    // cannot relaunch a finished activity.
                    outcomes += "$tab-exit-to-launcher"
                    break
                }
                clean("back-$tab")
                backToNav()
            }
            if (allTexts().isNotEmpty()) {
                navT("Home"); sleep(2_000); unlockIfNeeded()
                shot("batch14-61-final-home.png"); dump("final-home")
                check(tagCount("home-balance-label") > 0, "home lost at end")
            }
            outcomes.joinToString("; ")
        }
        finish("batch14-live")
    }
}

/** Run with airplane mode ON (adb). Home/prices/token/
 * browser/swap must degrade cleanly: cached or one-line
 * error + retry, never raw exception/host. */
@OptIn(ExperimentalTestApi::class)
class Batch14OfflineTest : Batch14Base() {
    @Test fun offline() {
        RtLog.line("== batch14 offline =="); armAutoLock()
        leg("offline-home") {
            sleep(3_000); unlockIfNeeded(); navT("Home"); sleep(8_000); unlockIfNeeded()
            shot("batch14-offline-home.png"); dump("offline-home"); clean("offline-home")
            check(tagCount("home-balance-label") > 0, "home missing offline")
            "home offline texts=" + allTexts().take(16)
        }
        leg("offline-token-browser-swap") {
            val opened = runCatching { openViaSearch("ETH", "Ethereum") }.getOrDefault(false)
            sleep(6_000); unlockIfNeeded()
            shot("batch14-offline-eth.png"); dump("offline-eth"); clean("offline-eth")
            backKey(); backToNav()
            navT("Browser"); sleep(4_000); unlockIfNeeded()
            shot("batch14-offline-browser.png"); dump("offline-browser"); clean("offline-browser")
            navT("Swap"); sleep(3_000); unlockIfNeeded()
            typeFirst("1"); sleep(6_000); unlockIfNeeded()
            shot("batch14-offline-swap.png"); dump("offline-swap"); clean("offline-swap")
            navT("More"); tapTag("more-nfts"); sleep(8_000); unlockIfNeeded()
            shot("batch14-offline-nfts.png"); dump("offline-nfts"); clean("offline-nfts")
            backKey(); backToNav(); navT("Home")
            "ethOpened=$opened browser/swap/nfts offline clean"
        }
        finish("batch14-offline")
    }
}

/** Run after airplane OFF: recovery without restart. */
@OptIn(ExperimentalTestApi::class)
class Batch14RecoveryTest : Batch14Base() {
    @Test fun recovery() {
        RtLog.line("== batch14 recovery =="); armAutoLock()
        leg("online-recovery") {
            sleep(3_000); unlockIfNeeded(); navT("Home"); sleep(10_000); unlockIfNeeded()
            shot("batch14-recovery-home.png"); dump("recovery-home"); clean("recovery-home")
            check(tagCount("home-balance-label") > 0, "home missing after recovery")
            "prices=" + allTexts().filter { it.contains("$") }.take(5)
        }
        finish("batch14-recovery")
    }
}

/** Run under font_scale 2.0 (adb). Every tab + Receive +
 * Settings must compose, nav labels present, no raw error. */
@OptIn(ExperimentalTestApi::class)
class Batch14LargeFontTest : Batch14Base() {
    @Test fun largeFont() {
        RtLog.line("== batch14 large font =="); armAutoLock()
        leg("font-home") {
            sleep(3_000); unlockIfNeeded(); navT("Home"); sleep(6_000); unlockIfNeeded()
            shot("batch14-font20-home.png"); dump("font-home"); clean("font-home")
            val m = metrics("font20")
            check(tagCount("home-balance-label") > 0, "home missing at font2.0")
            for (l in listOf("Home", "Send", "Swap", "Browser", "More")) {
                check(rule.onAllNodesWithText(l).fetchSemanticsNodes().isNotEmpty(), "nav label $l missing at font2.0")
            }
            scrollDown(3); shot("batch14-font20-home-scroll.png"); scrollUp(3)
            "home+nav labels at $m"
        }
        leg("font-tabs") {
            for (tab in listOf("Send", "Swap", "Browser", "More")) {
                nav(tab); sleep(2_500); unlockIfNeeded()
                shot("batch14-font20-${tab.lowercase()}.png"); dump("font-$tab"); clean("font-$tab")
                scrollDown(2); scrollUp(2)
            }
            "Send/Swap/Browser/More compose at font2.0"
        }
        leg("font-receive-settings-about") {
            navT("More"); tapTag("more-receive"); sleep(3_500); unlockIfNeeded()
            shot("batch14-font20-receive.png"); dump("font-receive"); clean("font-receive")
            backToNav(); navT("More"); tapTag("more-settings"); sleep(2_000); unlockIfNeeded()
            shot("batch14-font20-settings.png"); dump("font-settings"); clean("font-settings")
            scrollDown(3); shot("batch14-font20-settings-scroll.png"); scrollUp(3)
            backToNav(); navT("More"); tapTag("more-about"); sleep(2_000); unlockIfNeeded()
            shot("batch14-font20-about.png"); dump("font-about"); clean("font-about")
            backToNav(); navT("Home")
            "receive/settings/about at font2.0"
        }
        leg("font-rotation") {
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            sleep(2_500); unlockIfNeeded()
            shot("batch14-font20-landscape-home.png"); dump("font-landscape"); clean("font-landscape")
            val m = metrics("font20-landscape")
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            sleep(2_500); unlockIfNeeded()
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            navT("Home")
            "landscape at font2.0 $m, portrait restored"
        }
        finish("batch14-largefont")
    }
}
