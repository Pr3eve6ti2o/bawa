package com.bawa.wallet.ui

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * CONNECT3H live drive: real Uniswap + Aerodrome pages in
 * the in-app browser, EIP-1193 connect/sign/tx-review via
 * the injected provider, test mnemonic only, nothing
 * broadcast. Provider calls are issued from the page's own
 * JS context (evaluateJavascript) exactly as the site's
 * Connect button would; approvals are tapped on the native
 * sheets via compose semantics.
 */
@OptIn(ExperimentalTestApi::class)
class DappConnectLiveTest : RtBase() {
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val expectedAddress =
        "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    private fun findWebView(): WebView? {
        var found: WebView? = null
        fun walk(view: View) {
            if (view is WebView) found = view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            walk(rule.activity.window.decorView)
        }
        return found
    }

    private fun eval(script: String): String {
        val webView = findWebView() ?: return "<no-webview>"
        val latch = CountDownLatch(1)
        var result = "<timeout>"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            webView.evaluateJavascript(script) { value ->
                result = value ?: "null"
                latch.countDown()
            }
        }
        latch.await(15, TimeUnit.SECONDS)
        return result
    }

    private fun evalAsyncRequest(script: String) {
        eval(
            "window.__dappResult='pending';" +
                "($script).then(function(r){window.__dappResult=" +
                "JSON.stringify({ok:r});},function(e){" +
                "window.__dappResult=JSON.stringify(" +
                "{err:e&&e.code,msg:e&&e.message});});'started'",
        )
    }

    private fun awaitResult(timeoutMs: Long = 30_000): String {
        val end = System.currentTimeMillis() + timeoutMs
        var last = ""
        while (System.currentTimeMillis() < end) {
            last = eval("window.__dappResult||'none'")
            if (!last.contains("pending")) return last
            Thread.sleep(700)
        }
        return last
    }

    private fun importWallet() {
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
        if (has("Home") && !has("Create new wallet")) {
            ensureUnlocked()
            return
        }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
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
        rule.waitUntilExactlyOneExists(hasTestTag("home-balance-label"), 40_000)
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
        Thread.sleep(5_000)
        ensureUnlocked()
    }

    private fun openDapp(name: String, host: String) {
        repeat(3) {
            if (has("Search apps")) return@repeat
            runCatching { tapBottomNav(rule, "Browser") }
            Thread.sleep(3_000)
            ensureUnlocked()
        }
        dump("browser-list-$name")
        var searched = false
        if (!has(name)) {
            // Catalogue is long: search for the dApp by name.
            runCatching {
                rule.onNodeWithText("Search apps").performClick()
                Thread.sleep(1_000)
                rule.onNode(hasSetTextAction()).performTextInput(name)
                Thread.sleep(2_000)
                searched = true
            }
        }
        // After searching, the first match is the search
        // field's own text; the catalogue row is later.
        // Without search, the first match is the row
        // (later matches can be Learn headlines).
        val matches = rule.onAllNodesWithText(name)
        val index = if (searched) {
            matches.fetchSemanticsNodes().lastIndex
        } else {
            0
        }
        matches[index].performClick()
        Thread.sleep(2_000)
        ensureUnlocked()
        if (waitText("Open in wallet", 8_000)) tapText("Open in wallet")
        check(
            waitText("Open outside", 30_000),
            "browser chrome not shown for $host: ${allTexts().take(20)}",
        )
        Thread.sleep(12_000)
        ensureUnlocked()
        dump("dapp-$name")
    }

    @Test fun connectLive() {
        RtLog.reset()
        leg("import") {
            importWallet()
            "wallet imported (test mnemonic)"
        }
        leg("uniswap-provider") {
            openDapp("Uniswap", "app.uniswap.org")
            saveRootCapture(rule, "connect-01-uniswap.png")
            val probe = eval(
                "typeof window.ethereum + '|' + " +
                    "(window.ethereum&&window.ethereum.isBawaWallet) + '|' + " +
                    "(window.ethereum&&window.ethereum.isMetaMask) + '|' + " +
                    "(window.ethereum&&window.ethereum.chainId)",
            )
            RtLog.line("UNISWAP-PROBE $probe")
            check(probe.contains("object"), "no provider: $probe")
            check(probe.contains("true"), "not Bawa identity: $probe")
            check(probe.contains("false"), "isMetaMask must be false: $probe")
            "provider=$probe"
        }
        leg("uniswap-connect") {
            evalAsyncRequest(
                "window.ethereum.request({method:'eth_requestAccounts'})",
            )
            check(waitText("Connect site?", 20_000), "no connect sheet: ${allTexts().take(30)}")
            check(has("app.uniswap.org"), "host not on sheet")
            captureSheet("connect-02-sheet.png")
            dump("connect-sheet")
            // First-use ack if present.
            runCatching {
                rule.onNodeWithTag("dapp-first-use-ack").performClick()
                Thread.sleep(500)
            }
            rule.onNodeWithTag("dapp-connect-approve").performClick()
            val result = awaitResult()
            RtLog.line("UNISWAP-CONNECT $result")
            check(
                result.contains(expectedAddress, ignoreCase = true),
                "connected address mismatch: $result",
            )
            check(waitText("Connected", 10_000), "connected chip missing")
            saveRootCapture(rule, "connect-03-connected.png")
            "connected $result"
        }
        leg("uniswap-personal-sign") {
            evalAsyncRequest(
                "window.ethereum.request({method:'personal_sign'," +
                    "params:['hello from connect test','" + expectedAddress + "']})",
            )
            check(waitText("Sign message?", 20_000), "no sign sheet: ${allTexts().take(30)}")
            check(has("hello from connect test"), "message not shown verbatim")
            captureSheet("connect-04-sign.png")
            rule.onNodeWithTag("dapp-sign-approve").performClick()
            val result = awaitResult()
            RtLog.line("UNISWAP-SIGN $result")
            check(result.contains("0x"), "no signature: $result")
            "signed"
        }
        leg("uniswap-typed-data") {
            val typed = """{"types":{"EIP712Domain":[{"name":"name","type":"string"},{"name":"chainId","type":"uint256"}],"Mail":[{"name":"contents","type":"string"}]},"primaryType":"Mail","domain":{"name":"Test","chainId":1},"message":{"contents":"hi"}}"""
            evalAsyncRequest(
                "window.ethereum.request({method:'eth_signTypedData_v4'," +
                    "params:['" + expectedAddress + "'," +
                    "'" + typed.replace("'", "\\'") + "']})",
            )
            check(waitText("Sign typed data?", 20_000), "no typed sheet: ${allTexts().take(30)}")
            captureSheet("connect-05-typed.png")
            rule.onNodeWithTag("dapp-sign-approve").performClick()
            // Typed data is Unpriceable: the step-up challenge
            // must appear; complete it, then confirm again.
            if (waitText("Step-up check", 10_000)) {
                saveRootCapture(rule, "connect-05b-stepup.png")
                rule.onNode(hasSetTextAction())
                    .performTextInput("test-password-1")
                rule.onNodeWithText("Verify password").performClick()
                Thread.sleep(2_000)
                rule.onNodeWithTag("dapp-sign-approve").performClick()
            }
            val result = awaitResult()
            RtLog.line("UNISWAP-TYPED $result")
            check(result.contains("0x"), "no typed signature: $result")
            "typed signed"
        }
        leg("uniswap-tx-review-reject") {
            evalAsyncRequest(
                "window.ethereum.request({method:'eth_sendTransaction'," +
                    "params:[{from:'" + expectedAddress + "',to:'" +
                    expectedAddress + "',value:'0x0'}]})",
            )
            check(
                waitText("Confirm transaction?", 20_000),
                "no tx sheet: ${allTexts().take(30)}",
            )
            Thread.sleep(8_000)
            captureSheet("connect-06-tx.png")
            dump("tx-sheet")
            if (!has("Confirm transaction?")) {
                // The page navigated/reloaded during prepare:
                // the pending request must have rejected
                // (C10) — re-issue once on the settled page.
                val first = awaitResult(15_000)
                RtLog.line("UNISWAP-TX-INVALIDATED $first")
                check(first.contains("4001"), "expected invalidation 4001: $first")
                evalAsyncRequest(
                    "window.ethereum.request({method:'eth_sendTransaction'," +
                        "params:[{from:'" + expectedAddress + "',to:'" +
                        expectedAddress + "',value:'0x0'}]})",
                )
                check(
                    waitText("Confirm transaction?", 20_000),
                    "no tx sheet on retry: ${allTexts().take(30)}",
                )
                Thread.sleep(8_000)
                captureSheet("connect-06b-tx.png")
                dump("tx-sheet-retry")
            }
            rule.onNodeWithTag("dapp-reject").performClick()
            val result = awaitResult()
            RtLog.line("UNISWAP-TX-REJECT $result")
            check(result.contains("4001"), "expected 4001 reject: $result")
            "tx review shown, rejected 4001, nothing broadcast"
        }
        leg("refused-and-forged") {
            evalAsyncRequest(
                "window.ethereum.request({method:'eth_sign'," +
                    "params:['" + expectedAddress + "','0x00']})",
            )
            val refused = awaitResult(15_000)
            RtLog.line("REFUSED-ETH-SIGN $refused")
            check(refused.contains("4200"), "eth_sign must refuse 4200: $refused")
            // Forged bridge message without the token: dropped.
            eval(
                "window.__bawaNative.postMessage(JSON.stringify({" +
                    "token:'forged',id:999,method:'eth_requestAccounts'," +
                    "params:[]}));'sent'",
            )
            Thread.sleep(3_000)
            check(!has("Connect site?"), "forged bridge message opened a sheet")
            "eth_sign 4200, forged token dropped"
        }
        leg("disconnect") {
            rule.onNodeWithTag("dapp-disconnect").performClick()
            Thread.sleep(2_000)
            evalAsyncRequest(
                "window.ethereum.request({method:'eth_accounts'})",
            )
            val result = awaitResult(15_000)
            RtLog.line("AFTER-DISCONNECT $result")
            check(result.contains("[]"), "accounts not empty: $result")
            "disconnected, eth_accounts []"
        }
        back()
        leg("aerodrome-connect") {
            openDapp("Aerodrome", "aerodrome.finance")
            saveRootCapture(rule, "connect-07-aerodrome.png")
            val probe = eval(
                "typeof window.ethereum + '|' + " +
                    "(window.ethereum&&window.ethereum.isBawaWallet)",
            )
            RtLog.line("AERODROME-PROBE $probe")
            check(probe.contains("object"), "no provider on Aerodrome: $probe")
            evalAsyncRequest(
                "window.ethereum.request({method:'eth_requestAccounts'})",
            )
            check(waitText("Connect site?", 20_000), "no Aerodrome connect sheet")
            check(has("aerodrome.finance"), "Aerodrome host not on sheet")
            captureSheet("connect-08-aerodrome-sheet.png")
            rule.onNodeWithTag("dapp-connect-approve").performClick()
            val result = awaitResult()
            RtLog.line("AERODROME-CONNECT $result")
            check(
                result.contains(expectedAddress, ignoreCase = true),
                "Aerodrome connect mismatch: $result",
            )
            // Aerodrome may ask to switch to Base itself; if a
            // switch sheet appears, approve and record.
            Thread.sleep(4_000)
            if (has("Switch network?")) {
                saveRootCapture(rule, "connect-09-switch.png")
                rule.onNodeWithTag("dapp-switch-approve").performClick()
                Thread.sleep(2_000)
                RtLog.line("AERODROME-SWITCH approved")
            }
            val chain = eval("window.ethereum.chainId")
            RtLog.line("AERODROME-CHAIN $chain")
            "aerodrome connected chain=$chain"
        }
        RtLog.line(
            "CONNECT-LIVE DONE failures=${failures.size} $failures",
        )
        check(failures.isEmpty(), "legs failed: $failures")
    }

    /** Bottom sheets are separate windows: capture last root. */
    private fun captureSheet(name: String) {
        runCatching {
            Thread.sleep(1_800)
            rule.waitForIdle()
            val roots = rule.onAllNodes(
                androidx.compose.ui.test.isRoot(),
            )
            val bitmap = roots[0]
                .captureToImage().asAndroidBitmap()
            val dir = androidx.test.platform.app
                .InstrumentationRegistry.getInstrumentation()
                .targetContext.getExternalFilesDir(null)
            java.io.FileOutputStream(java.io.File(dir, name)).use {
                bitmap.compress(
                    android.graphics.Bitmap.CompressFormat.PNG, 100, it,
                )
            }
        }
    }
}
