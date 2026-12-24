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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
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

/**
 * W2C2 real-app drive, on local Anvil (automine on):
 *
 *  1. The mode is enabled in Settings → Defense System.
 *  2. A send to a first-time recipient reaches the review and
 *     the allowlist gate fires: the block is shown and the
 *     confirm control is disarmed.
 *  3. "Add to contacts" from the block opens the shipped
 *     editor prefilled with the resolved address; saving a
 *     name returns to the SAME review with the block cleared
 *     and the send proceeds to confirmation.
 *  4. A second send to the now-contact address shows no block
 *     (exact match is silent).
 *  5. With the mode switched off, a send to another first-time
 *     recipient shows no block (mode off = today's flow).
 */
@OptIn(ExperimentalTestApi::class)
class W2C2AllowlistAnvilTest {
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

    private fun setAllowlist(on: Boolean) {
        tapNav("Settings")
        // DU-4 adaptation (recorded in branches/DU-4-settings-hub.md):
        // the toggle lives in the hub's Security & privacy sub-screen.
        // (VM verification fix, 4 Dec: the first call follows
        // addAnvilNetwork, which ends on the Networks
        // sub-screen — re-tapping the active Settings tab
        // does not reset to the hub, so when the hub row is
        // absent, go Back to the hub first.)
        val hubReady = try {
            rule.waitUntilExactlyOneExists(
                androidx.compose.ui.test.hasTestTag("settings-hub-security"),
                5_000,
            )
            true
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            false
        }
        if (!hubReady) {
            // The sub-screen shell's Back row scrolls with
            // its column; after the network add it is
            // off-screen and a bare click is dropped.
            rule.onNodeWithText("← Back").performScrollTo()
            rule.onNodeWithText("← Back").performClick()
            rule.waitUntilExactlyOneExists(
                androidx.compose.ui.test.hasTestTag("settings-hub-security"),
                10_000,
            )
        }
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(hasText("Address allowlist"), 10_000)
        rule.onNodeWithTag("defense-allowlist").performScrollTo()
        val switchNode = rule.onNodeWithTag("defense-allowlist")
        val state = switchNode.fetchSemanticsNode().config[
            androidx.compose.ui.semantics.SemanticsProperties.ToggleableState
        ]
        val isOn = state == androidx.compose.ui.state.ToggleableState.On
        if (isOn != on) {
            switchNode.performClick()
            Thread.sleep(500)
        }
    }

    /** Drives one send form fill to the review stage. */
    private fun driveToReview(recipient: String) {
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        Thread.sleep(3_000)
        // S6 verification adaptation (recorded in
        // branches/S6-2-device-trust.md): the custom-chain row
        // can sit outside the Portfolio lazy list's composed
        // window, where a direct performScrollTo finds no node
        // (reproduced 3x in the S6 run; the failure point is
        // Portfolio composition, before any review surface —
        // not an S6 change). G4's identical drive solves this
        // with a scrollable search; the same fallback is used
        // here. No assertion or gate is touched.
        var found = rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()
        if (!found) {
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
        }
        assertTrue("custom chain row never appeared in Portfolio", found)
        rule.onNodeWithText("Anvil Local").performScrollTo()
        rule.onNodeWithText("Anvil Local").performClick()
        Thread.sleep(2_000)
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        val sendIndex = sendNodes.indices.minByOrNull { sendNodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Send")[sendIndex].performClick()
        Thread.sleep(1_500)
        save("w2c2-diag-sendform-${recipient.takeLast(4)}.png")
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput(recipient)
        // (VM verification fix, 4 Dec: individual keypad
        // presses are intermittently dropped under emulator
        // load — a different key on a different drive in
        // successive runs, with the form itself captured fresh
        // and correct each time. The entry is therefore made
        // with a bounded retry: clear the buffer, press ".1",
        // and prove the headline reached "0.1" before
        // reviewing; the product behaviour under test — the
        // review and its gate — is unchanged.)
        var entered = false
        for (attempt in 1..3) {
            rule.onNodeWithTag("keypad-back").performScrollTo()
            repeat(8) { rule.onNodeWithTag("keypad-back").performClick() }
            rule.onNodeWithTag("keypad-dot").performScrollTo()
            rule.onNodeWithTag("keypad-dot").performClick()
            rule.onNodeWithTag("keypad-1").performScrollTo()
            rule.onNodeWithTag("keypad-1").performClick()
            entered = try {
                rule.waitUntilExactlyOneExists(hasText("0.1"), 3_000)
                true
            } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
                false
            }
            if (entered) break
        }
        assertTrue("amount 0.1 could not be entered on the keypad", entered)
        save("w2c2-diag-filled-${recipient.takeLast(4)}.png")
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        Thread.sleep(2_000)
        save("w2c2-diag-review-${recipient.takeLast(4)}.png")
        rule.waitUntilExactlyOneExists(hasText("Send 0.1 ETH"), 20_000)
    }

    private fun gatePresent(): Boolean =
        rule.onAllNodesWithText("First payment to this address")
            .fetchSemanticsNodes().isNotEmpty()

    @Test
    fun allowlistGateFiresClearsViaContactAndStaysSilentWhenOff() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()
        setAllowlist(true)

        // (2) First-time recipient: the gate fires and disarms.
        driveToReview(anvilAccount0)
        assertTrue("gate did not fire for a first-time recipient", gatePresent())
        rule.onNodeWithText("Send 0.1 ETH").assertIsNotEnabled()
        save("w2c2-review-gated-realapp.png")

        // (3) Add to contacts from the block: the editor opens
        // prefilled with the resolved address; saving returns
        // to the same review with the block cleared.
        rule.onNodeWithTag("allowlist-add-contact").performScrollTo()
        rule.onNodeWithTag("allowlist-add-contact").performClick()
        rule.waitUntilExactlyOneExists(hasText("Add contact"), 15_000)
        rule.onNodeWithTag("contact-name-field").performTextInput("Anvil Friend")
        rule.onNodeWithTag("contact-save").performClick()
        rule.waitUntilExactlyOneExists(hasText("Send 0.1 ETH"), 20_000)
        Thread.sleep(1_000)
        assertTrue("gate still present after the contact save", !gatePresent())
        save("w2c2-review-after-contact.png")
        // (VM verification fix, 4 Dec: the CTA sits below the
        // fold under the screening banner — a bare performClick
        // on the out-of-viewport node was silently dropped and
        // no transaction was ever broadcast. Scroll first.)
        rule.onNodeWithText("Send 0.1 ETH").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 40_000)
        rule.onNodeWithText("Done").performClick()
        Thread.sleep(1_500)

        // (4) The same address is now a contact: silent — and
        // the send itself proceeds with no acknowledgement.
        driveToReview(anvilAccount0)
        assertTrue("gate fired for a contact address", !gatePresent())
        rule.onNodeWithText("Send 0.1 ETH").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 40_000)
        rule.onNodeWithText("Done").performClick()
        Thread.sleep(1_500)

        // (5) Mode off: a different first-time recipient is
        // today's flow — no block.
        setAllowlist(false)
        driveToReview(anvilAccount1)
        assertTrue("gate fired with the mode off", !gatePresent())
        save("w2c2-review-mode-off.png")
    }
}
