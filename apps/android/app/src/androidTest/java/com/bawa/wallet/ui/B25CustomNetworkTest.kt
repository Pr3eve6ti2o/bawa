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

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * B25 exit check: add a custom network (local Anvil, chainId
 * 31337) through the Settings form — the app verifies the RPC
 * live before saving — then complete a real send on it through
 * the production pipeline and prove it on-chain.
 */
@OptIn(ExperimentalTestApi::class)
class B25CustomNetworkTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val myAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val anvilAccount0 = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
    private val rpcUrl = "http://10.0.2.2:8545"

    private val http = OkHttpClient()

    private fun rpc(method: String, params: String): String {
        val body = """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(rpcUrl).post(body).build()
        return http.newCall(req).execute().use { it.body!!.string() }
    }

    private fun balanceWei(address: String): BigInteger {
        val out = rpc("eth_getBalance", """["$address","latest"]""")
        val hex = Regex("\"result\":\"(0x[0-9a-fA-F]+)\"").find(out)?.groupValues?.get(1)
            ?: error("no balance in $out")
        return BigInteger(hex.removePrefix("0x"), 16)
    }

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun passGateIfPresent() {
        val gates = rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes()
        if (gates.isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
        }
    }

    private fun importWallet() {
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
        // PR-1 adaptation (recorded in
        // branches/PR-1-onboarding-completion.md): vault
        // creation now ends on the ready step — Skip
        // dismisses it into the app this drive expects.
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
    }

    @Test
    fun addCustomNetworkAndSendOnIt() {
        // Fund the imported account on Anvil (test chain only).
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        val recipientBefore = balanceWei(anvilAccount0)

        importWallet()

        // Settings → Networks: add Anvil as a custom network.
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // Settings is a hub now — the form lives in its Networks
        // sub-screen, so the hub row opens first.
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
        rule.onNodeWithTag("more-settings").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        // RECHECK F2: the "Built in" sentinel lives inside
        // the collapsed networks-intro-details expander
        // (QA-015) and is not composable until expanded —
        // waiting on it was stale. Wait on the form field
        // the test actually uses.
        rule.waitUntilExactlyOneExists(hasTestTag("net-name"), 10_000)
        rule.onNodeWithTag("net-name").performScrollTo()
        rule.onNodeWithTag("net-name").performTextInput("Anvil Local")
        rule.onNodeWithTag("net-chain-id").performTextInput("31337")
        rule.onNodeWithTag("net-rpc").performTextInput(rpcUrl)
        rule.onNodeWithTag("net-symbol").performTextInput("ETH")
        rule.onNodeWithTag("net-add").performScrollTo()
        rule.onNodeWithTag("net-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Anvil Local added."), 30_000)
        save("b25-networks.png")

        // Portfolio shows the custom chain's balance (1 ETH). The
        // row sits at the bottom of a long LazyColumn, so scroll
        // the list to it with performScrollToNode.
        tapNav("Home")
        rule.waitUntilExactlyOneExists(hasTestTag("hero-total"), 20_000)
        Thread.sleep(4_000) // let the post-add refresh land
        save("b25-portfolio.png")
        var found = rule.onAllNodesWithText("ETH").fetchSemanticsNodes().isNotEmpty()
        if (!found) {
            val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(hasScrollAction())[i]
                        .performScrollToNode(hasText("ETH"))
                }
                if (rule.onAllNodesWithText("ETH").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    break
                }
            }
        }
        assertTrue("custom chain row never appeared in Portfolio", found)
        Thread.sleep(1_000)

        // Open the Anvil ETH asset and send 0.1 ETH to Anvil #0.
        // ("Send" also exists in the bottom nav — pick the topmost
        // match, which is the token page's own button.)
        rule.onAllNodesWithText("ETH")[0].performClick()
        Thread.sleep(2_000)
        // Unified ETH row opens chain holdings; pick Anvil.
        if (rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText("Anvil Local").performClick()
            Thread.sleep(2_000)
        }
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        val sendIndex = sendNodes.indices.minByOrNull { sendNodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Send")[sendIndex].performClick()
        Thread.sleep(1_500)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasTestTag("send-review-cta"), 15_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(anvilAccount0)
        // G13: the amount is entered on the wallet's own keypad
        // now (dot then 1 gives "0.1"); there is no amount text
        // field any more.
        rule.onNodeWithTag("keypad-dot").performScrollTo()
        rule.onNodeWithTag("keypad-dot").performClick()
        rule.onNodeWithTag("keypad-1").performClick()
        rule.onNodeWithTag("send-review-cta").performClick()
        Thread.sleep(2_000)
        passGateIfPresent()
        // Screening on an unknown chain degrades to the B17
        // acknowledgement path when it cannot run.
        listOf("screen-failure-ack", "token-contract-ack").forEach { tag ->
            if (rule.onAllNodesWithText("").fetchSemanticsNodes().isNotEmpty()) {
                val found = runCatching {
                    rule.onNodeWithTag(tag).fetchSemanticsNode()
                }.getOrNull()
                if (found != null) rule.onNodeWithTag(tag).performClick()
            }
        }
        rule.waitUntilExactlyOneExists(hasText("Send 0.1 ETH"), 20_000)
        save("b25-review.png")
        rule.onNodeWithText("Send 0.1 ETH").performClick()
        Thread.sleep(4_000)
        save("b25-after-confirm.png")

        // On-chain proof: the recipient gained exactly 0.1 ETH.
        val expected = recipientBefore + BigInteger("100000000000000000")
        val deadline = System.currentTimeMillis() + 30_000
        var now = balanceWei(anvilAccount0)
        while (now != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(1_000)
            now = balanceWei(anvilAccount0)
        }
        assertTrue("recipient balance $now != expected $expected", now == expected)
    }
}
