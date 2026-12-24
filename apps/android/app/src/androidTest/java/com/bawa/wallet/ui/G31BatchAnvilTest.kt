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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
 * G31 / W4-13 exit check: a real two-leg batch on local
 * Anvil through the production UI — both legs prepared by
 * the full per-leg pipeline, executed as two sequential
 * transactions, and both recipients' balances move by
 * exactly their leg amounts on-chain. Modelled on
 * G4AnvilResultE2ETest's drive.
 */
@OptIn(ExperimentalTestApi::class)
class G31BatchAnvilTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val myAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val anvilAccount0 = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
    private val anvilAccount1 = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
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

    @Test
    fun twoLegBatchLandsOnChain() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        val before0 = balanceWei(anvilAccount0)
        val before1 = balanceWei(anvilAccount1)

        importWallet()

        // Add Anvil as a custom network (B25 drive).
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // the form lives in the hub's Networks sub-screen.
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("net-name"), 10_000)
        rule.onNodeWithTag("net-name").performScrollTo()
        rule.onNodeWithTag("net-name").performTextInput("Anvil Local")
        rule.onNodeWithTag("net-chain-id").performTextInput("31337")
        rule.onNodeWithTag("net-rpc").performTextInput(rpcUrl)
        rule.onNodeWithTag("net-symbol").performTextInput("ETH")
        rule.onNodeWithTag("net-add").performScrollTo()
        rule.onNodeWithTag("net-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Anvil Local added."), 30_000)

        // Back out of Settings overlay to the tab shell.
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        Thread.sleep(1_000)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        Thread.sleep(1_000)
        // C4 adaptation: unified Home has no per-chain row.
        // Send tab -> Asset picker -> Anvil Local chain row.
        tapNav("Send")
        rule.waitUntilExactlyOneExists(hasText("Asset"), 20_000)
        Thread.sleep(2_000)
        rule.onAllNodesWithText("ETH ·", substring = true)[0].performClick()
        Thread.sleep(2_000)
        runCatching {
            rule.onAllNodes(hasSetTextAction())[0].performTextInput("Anvil")
            Thread.sleep(2_000)
        }
        var foundRow = rule.onAllNodesWithText("Anvil Local", substring = true).fetchSemanticsNodes().isNotEmpty()
        var scrollTries = 0
        while (!foundRow && scrollTries < 8) {
            val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(hasScrollAction())[i]
                        .performScrollToNode(hasText("Anvil Local", substring = true))
                }
                if (rule.onAllNodesWithText("Anvil Local", substring = true).fetchSemanticsNodes().isNotEmpty()) {
                    foundRow = true
                    break
                }
            }
            scrollTries++
        }
        rule.onAllNodesWithText("Anvil Local", substring = true)[0].performClick()
        Thread.sleep(2_000)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)

        // Into the batch flow; the asset rides along.
        rule.onNodeWithTag("send-batch-open").performScrollTo()
        rule.onNodeWithTag("send-batch-open").performClick()
        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasTestTag("batch-recipient-0"), 15_000,
        )
        rule.onNodeWithTag("batch-recipient-0").performTextInput(anvilAccount0)
        rule.onNodeWithTag("batch-amount-0").performTextInput("0.1")
        // The editor opens with TWO blank legs by design —
        // no add-leg tap is needed (or wanted: a third empty
        // leg would sit BLOCKED in the review).
        rule.onNodeWithTag("batch-recipient-1").performTextInput(anvilAccount1)
        rule.onNodeWithTag("batch-amount-1").performTextInput("0.2")
        save("g31-batch-editor.png")
        rule.onNodeWithTag("batch-review").performScrollTo()
        rule.onNodeWithTag("batch-review").performClick()

        // Preparation runs the per-leg pipeline against Anvil;
        // acknowledge any screening-failure gates, then start
        // once the button enables.
        rule.waitUntilExactlyOneExists(hasText("Total to send"), 30_000)
        Thread.sleep(2_000)
        save("g31-batch-review-anvil.png")
        val startDeadline = System.currentTimeMillis() + 60_000
        var started = false
        while (System.currentTimeMillis() < startDeadline && !started) {
            listOf(
                "batch-screen-ack-0", "batch-screen-ack-1", "batch-token-ack-0", "batch-token-ack-1",
                // AUD-006 (AUDF-A): a permanently failed recipient
                // screen now gates the batch start behind its own
                // ack — tick it like the other screening gates
                // (adaptation recorded in AUDF-A's branch file).
                "batch-recipient-screen-ack-0", "batch-recipient-screen-ack-1",
            )
                .forEach { tag ->
                    val node = runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode() }.getOrNull()
                    // S6-2 verification adaptation (recorded in
                    // branches/S6-2-device-trust.md): the device-
                    // trust WARN banner lengthened the review by
                    // one callout, so an ack checkbox can sit
                    // below the fold and a bare click there is
                    // dropped — scroll it into view first, the
                    // same adaptation AUDF-A applied to the
                    // batch-start button below. The ack itself
                    // is still required and still clicked.
                    if (node != null) runCatching {
                        rule.onNodeWithTag(tag).performScrollTo()
                        rule.onNodeWithTag(tag).performClick()
                    }
                }
            val enabled = runCatching {
                rule.onNodeWithTag("batch-start").assertIsEnabled()
                true
            }.getOrDefault(false)
            if (enabled) {
                // AUD-006's ack rows lengthened the review — the
                // start button can sit below the fold (or under
                // the nav) and a click there is silently dropped;
                // scroll it into view first (adaptation recorded
                // in AUDF-A's branch file).
                runCatching { rule.onNodeWithTag("batch-start").performScrollTo() }
                Thread.sleep(500)
                rule.onNodeWithTag("batch-start").performClick()
                started = true
            } else {
                Thread.sleep(1_000)
            }
        }
        assertTrue("batch never became startable", started)

        rule.waitUntilExactlyOneExists(
            androidx.compose.ui.test.hasTestTag("batch-summary"), 90_000,
        )
        val summary = rule.onNodeWithTag("batch-summary").fetchSemanticsNode()
        assertTrue(summary != null)
        rule.onNodeWithText("2 of 2 sent", substring = true).assertExists()
        save("g31-batch-done-anvil.png")

        // On-chain proof: each recipient gained exactly its leg.
        assertTrue(
            "leg 1 recipient balance wrong",
            balanceWei(anvilAccount0) == before0 + BigInteger("100000000000000000"),
        )
        assertTrue(
            "leg 2 recipient balance wrong",
            balanceWei(anvilAccount1) == before1 + BigInteger("200000000000000000"),
        )
    }
}
