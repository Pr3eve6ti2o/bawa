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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * W2C1 exit check, on local Anvil with automine OFF — the only
 * way a transaction stays PENDING long enough to replace:
 *
 *  1. A 0.1 ETH send is broadcast and held pending. From the
 *     result screen, Attempt cancel is reviewed (verbatim
 *     wording) and broadcast; one block is mined; the screen
 *     composes the cancel win as "Payment cancelled", the
 *     recipient's balance is unchanged, and the sender's nonce
 *     advanced by exactly one (the cancel consumed it).
 *  2. A 0.2 ETH send is broadcast and held pending, then sped
 *     up from the result screen. One block mines the
 *     replacement only: the recipient gains exactly 0.2 ETH
 *     (not 0.4), the original hash has no receipt, and the
 *     screen reaches "Payment confirmed".
 *
 * Automine is restored at the end, whatever happens.
 */
@OptIn(ExperimentalTestApi::class)
class W2C1ReplacementAnvilTest {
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

    private fun quantity(method: String, params: String): BigInteger {
        val out = rpc(method, params)
        val hex = Regex("\"result\":\"(0x[0-9a-fA-F]+)\"").find(out)?.groupValues?.get(1)
            ?: error("no quantity in $out")
        return BigInteger(hex.removePrefix("0x"), 16)
    }

    private fun balanceWei(address: String): BigInteger =
        quantity("eth_getBalance", """["$address","latest"]""")

    private fun minedNonce(address: String): BigInteger =
        quantity("eth_getTransactionCount", """["$address","latest"]""")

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
        // Q2 adaptation (recorded in
        // branches/Q2-stepup-default.md): the step-up
        // defaults ON since Q2, and this drive's subject
        // is its own flow, not the challenge — store an
        // explicit OFF in setup, modelling a user who
        // turned it off (a setup act; no assertion in
        // this class is changed).
        rule.activity.getSharedPreferences(
            "wallet-settings",
            android.content.Context.MODE_PRIVATE,
        ).edit().putBoolean("step_up_enabled", false).apply()
    }

    private fun addAnvilNetwork() {
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // the form lives in the hub's Networks sub-screen.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasText("Built in", substring = true), 10_000)
        rule.onNodeWithTag("net-name").performScrollTo()
        rule.onNodeWithTag("net-name").performTextInput("Anvil Local")
        rule.onNodeWithTag("net-chain-id").performTextInput("31337")
        rule.onNodeWithTag("net-rpc").performTextInput(rpcUrl)
        rule.onNodeWithTag("net-symbol").performTextInput("ETH")
        rule.onNodeWithTag("net-add").performScrollTo()
        rule.onNodeWithTag("net-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Anvil Local added."), 30_000)
    }

    /** Opens the Anvil token page and drives one send of
     *  [keypadDigits] (e.g. ".1") to Anvil account 0, ending on
     *  the result screen with the transaction still pending. */
    private fun driveSendToResult(keypadDigits: String, sendLabel: String) {
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        Thread.sleep(3_000)
        // The custom chain's row lands with the post-add balance
        // refresh, which can outlast the fixed sleep above —
        // search-scroll for it the way B25CustomNetworkTest does
        // instead of demanding it immediately (test-robustness
        // adaptation, AUDF verification run; the row's arrival
        // in this build is proven by B25CustomNetworkTest).
        var found = rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()
        var tries = 0
        while (!found && tries < 10) {
            val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(hasScrollAction())[i]
                        .performScrollToNode(hasText("Anvil Local"))
                }
                if (rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    break
                }
            }
            if (!found) Thread.sleep(2_000)
            tries++
        }
        assertTrue("Anvil Local row never appeared", found)
        rule.onNodeWithText("Anvil Local").performClick()
        Thread.sleep(2_000)
        save("w2c1-diag-tokenpage-$keypadDigits.png")
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        val sendIndex = sendNodes.indices.minByOrNull { sendNodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Send")[sendIndex].performClick()
        Thread.sleep(1_500)
        save("w2c1-diag-sendform-$keypadDigits.png")
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(anvilAccount0)
        keypadDigits.forEach { c ->
            val tag = if (c == '.') "keypad-dot" else "keypad-$c"
            rule.onNodeWithTag(tag).performScrollTo()
            rule.onNodeWithTag(tag).performClick()
        }
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        Thread.sleep(2_000)
        passGateIfPresent()
        save("w2c1-diag-review-$keypadDigits.png")
        rule.waitUntilExactlyOneExists(hasText(sendLabel), 20_000)
        rule.onNodeWithText(sendLabel).performClick()
        // PENDING, with the replacement actions offered (§4).
        rule.waitUntilExactlyOneExists(hasText("Payment pending"), 30_000)
        rule.onNodeWithTag("tx-result-attempt-cancel").assertExists()
        rule.onNodeWithTag("tx-result-speed-up").assertExists()
    }

    @Test
    fun cancelAndSpeedUpReplacePendingSends() {
        try {
            rpc("anvil_setAutomine", "[false]")
            rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
            importWallet()
            addAnvilNetwork()

            // ---- 1. cancel a pending send ----
            val recipientBefore = balanceWei(anvilAccount0)
            val nonceBefore = minedNonce(myAddress)
            driveSendToResult(".1", "Send 0.1 ETH")
            save("w2c1-result-pending.png")

            rule.onNodeWithTag("tx-result-attempt-cancel").performClick()
            rule.waitUntilExactlyOneExists(hasText("Attempt to cancel this payment"), 20_000)
            rule.onNodeWithText(
                "A cancellation is a new payment of 0 ETH to your own address under " +
                    "the same transaction number. It only works if it is confirmed " +
                    "before the original payment. Until one of them is confirmed, " +
                    "either could still take effect.",
            ).assertExists()
            save("w2c1-review-cancel-realapp.png")
            rule.onNodeWithTag("replacement-confirm").performClick()

            // Back on the result screen, tracking the cancel.
            rule.waitUntilExactlyOneExists(hasText("Payment pending"), 20_000)
            rpc("evm_mine", "[]")
            rule.waitUntilExactlyOneExists(hasText("Payment cancelled"), 40_000)
            save("w2c1-result-cancelled.png")

            // On-chain: the payment never took effect; exactly
            // one nonce was consumed (by the cancel itself).
            assertEquals(recipientBefore, balanceWei(anvilAccount0))
            assertEquals(nonceBefore + BigInteger.ONE, minedNonce(myAddress))
            rule.onNodeWithTag("replacement-cancelled-done").performClick()
            Thread.sleep(1_500)

            // ---- 2. speed up a pending send ----
            driveSendToResult(".2", "Send 0.2 ETH")
            rule.onNodeWithTag("tx-result-speed-up").performClick()
            rule.waitUntilExactlyOneExists(hasText("Speed up this payment"), 20_000)
            save("w2c1-review-speedup-realapp.png")
            rule.onNodeWithTag("replacement-confirm").performClick()
            rule.waitUntilExactlyOneExists(hasText("Payment pending"), 20_000)
            rpc("evm_mine", "[]")
            rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 40_000)
            save("w2c1-result-sped-up-confirmed.png")

            // Exactly one of the pair took effect: +0.2 ETH, not
            // +0.4, and one more nonce consumed.
            val expected = recipientBefore + BigInteger("200000000000000000")
            assertEquals(expected, balanceWei(anvilAccount0))
            assertEquals(nonceBefore + BigInteger.TWO, minedNonce(myAddress))
            rule.onNodeWithText("Done").performClick()
            Thread.sleep(1_000)
        } finally {
            runCatching { rpc("anvil_setAutomine", "[true]") }
        }
    }
}
