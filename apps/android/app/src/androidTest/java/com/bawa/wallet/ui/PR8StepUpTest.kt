package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * PR-8 (pipeline plan 7.11) signing drives on local
 * Anvil with the step-up threshold set to $100 through
 * the Settings UI:
 *  - disabled (explicitly turned off — since Q2 the
 *    default is ON, so this leg stores an OFF first): an
 *    above-threshold send lands directly, no challenge —
 *    the stored-off proof;
 *  - enabled, below threshold: lands with no challenge;
 *  - enabled, above threshold: the challenge dialog
 *    blocks the signing; a wrong password signs nothing;
 *    Cancel signs nothing; completing the check returns
 *    to the review and the final confirm lands WITHOUT
 *    a second challenge (the 60 s one-shot grant); a
 *    second above-threshold send challenges AGAIN
 *    (the grant is one-shot, consumed by the landing).
 * The AVD test vault has no biometric device key, so
 * the password-only variant is what these drives prove
 * (the dialog must state exactly that).
 * Methods run one per process with a pm clear between.
 */
@OptIn(ExperimentalTestApi::class)
class PR8StepUpTest {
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

    private fun balanceWei(who: String): BigInteger {
        val out = rpc("eth_getBalance", """["$who","latest"]""")
        val hex = Regex(""""result":"(0x[0-9a-fA-F]+)"""").find(out)?.groupValues?.get(1)
            ?: error("no balance in $out")
        return BigInteger(hex.removePrefix("0x"), 16)
    }

    private fun save(name: String) {
        // With the step-up dialog open there are two roots
        // (activity + dialog window); the dialog is the
        // last root and the surface worth capturing then.
        val roots = rule.onAllNodes(androidx.compose.ui.test.isRoot())
        val count = roots.fetchSemanticsNodes().size
        val bitmap = roots[count - 1].captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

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
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
    }

    private fun addAnvilNetwork() {
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        // ADJ adaptation (recorded in
        // branches/ADJ-adjudications.md): QA-015 folded the
        // Networks intro paragraphs behind the
        // networks-intro-details expander — wait on the
        // form's tag, expand, and the original "Built in"
        // wait stands.
        rule.waitUntilExactlyOneExists(hasTestTag("net-name"), 10_000)
        rule.onNodeWithTag("networks-intro-details").performClick()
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

    /** Q2 adaptation (Bawa, 7 Dec 2026): the step-up
     *  default flipped ON, so a bare toggle click no longer
     *  means "enable" — read the switch's own state and click
     *  only on a mismatch. Assertions downstream are
     *  unchanged. */
    private fun setStepUpToggle(wantOn: Boolean) {
        // Called from the Networks sub-screen (addAnvilNetwork's
        // end state): sub-screens carry no bottom nav, so Back
        // returns to the hub first (DU4's pattern).
        rule.onNodeWithText("← Back").performScrollTo()
        rule.onNodeWithText("← Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("Defense System report", substring = true), 10_000,
        )
        rule.onNodeWithTag("stepup-enabled").performScrollTo()
        val state = rule.onNodeWithTag("stepup-enabled").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.ToggleableState]
        if ((state == androidx.compose.ui.state.ToggleableState.On) != wantOn) {
            rule.onNodeWithTag("stepup-enabled").performClick()
            Thread.sleep(500)
        }
    }

    private fun enableStepUp100() {
        setStepUpToggle(true)
        rule.waitUntilExactlyOneExists(hasText("Step-up above (US dollars): $1000"), 10_000)
        rule.onNodeWithText("Step-up above (US dollars): $1000").performScrollTo()
        rule.onNodeWithText("Step-up above (US dollars): $1000").performClick()
        rule.waitUntilExactlyOneExists(hasText("$100"), 10_000)
        rule.onNodeWithText("$100").performClick()
        Thread.sleep(500)
    }

    /** G4's proven route: the custom chain's Portfolio
     *  row opens the chain page (native asset + Send
     *  action). Scroll the row into composition with
     *  performScrollToNode if needed, settle, then a
     *  plain click — a performScrollTo immediately
     *  before the click races the list's recomposition
     *  and loses the node. */
    private fun clickAnvilEthRow() {
        Thread.sleep(4_000)
        var found = rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()
        if (!found) {
            val scrollables = rule.onAllNodes(
                androidx.compose.ui.test.hasScrollAction(),
            ).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[i]
                        .performScrollToNode(hasText("Anvil Local"))
                }
                if (rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    break
                }
            }
        }
        assertTrue("custom chain row never appeared in Portfolio", found)
        Thread.sleep(1_000)
        rule.onNodeWithText("Anvil Local").performClick()
        Thread.sleep(2_000)
    }

    /** Drives a send up to (and including) tapping the
     *  review's confirm CTA. */
    private fun driveSendToReviewConfirm(digits: String, sendLabel: String) {
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        clickAnvilEthRow()
        val sendDeadline = System.currentTimeMillis() + 20_000
        while (rule.onAllNodesWithText("Send").fetchSemanticsNodes().isEmpty() &&
            System.currentTimeMillis() < sendDeadline
        ) {
            Thread.sleep(250)
        }
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        assertTrue("token page Send action never appeared", sendNodes.isNotEmpty())
        val sendIndex = sendNodes.indices.minByOrNull { sendNodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Send")[sendIndex].performClick()
        Thread.sleep(1_500)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(anvilAccount0)
        digits.forEach { c ->
            val tag = if (c == '.') "keypad-dot" else "keypad-$c"
            rule.onNodeWithTag(tag).performScrollTo()
            rule.onNodeWithTag(tag).performClick()
            Thread.sleep(300)
        }
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        Thread.sleep(2_000)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText(sendLabel), 20_000)
        rule.onNodeWithText(sendLabel).performScrollTo().performClick()
    }

    private fun challengePresent(): Boolean =
        rule.onAllNodesWithTag("stepup-password").fetchSemanticsNodes().isNotEmpty()

    @Test
    fun disabledStepUpAboveThresholdSendLandsDirectly() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()
        // Q2: the default is ON now, so the disabled leg must
        // turn the step-up off explicitly (a stored OFF, which
        // the flipped default must not override) before it can
        // prove the no-challenge landing.
        setStepUpToggle(false)
        val before = balanceWei(anvilAccount0)
        driveSendToReviewConfirm(".1", "Send 0.1 ETH")
        Thread.sleep(2_500)
        assertTrue("no challenge may appear while step-up is off", !challengePresent())
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 60_000)
        assertEquals(
            before + BigInteger("100000000000000000"), balanceWei(anvilAccount0),
        )
    }

    /**
     * The custom Anvil chain's ETH row carries no USD
     * price, so with step-up enabled EVERY send on it is
     * unpriceable — and the shipped policy (PR-8: an
     * unpriceable signing requires the step-up when
     * enabled) challenges even a 0.001 ETH send. This
     * leg proves that rule end-to-end; the priced
     * below-threshold rule itself is pinned by the JVM
     * StepUpPolicy suite (no reachable priced chain can
     * stage it: the test account holds no mainnet funds).
     */
    @Test
    fun unpriceableChainSendChallengesAtAnyAmount() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()
        enableStepUp100()
        val before = balanceWei(anvilAccount0)
        driveSendToReviewConfirm(".001", "Send 0.001 ETH")
        rule.waitUntilExactlyOneExists(hasTestTag("stepup-password"), 30_000)
        Thread.sleep(500)
        save("pr8-challenge-unpriceable.png")
        rule.onNodeWithTag("stepup-password").performTextInput("test-password-1")
        rule.onNodeWithTag("stepup-verify-password").performClick()
        rule.waitUntilExactlyOneExists(hasText("Send 0.001 ETH"), 20_000)
        rule.onNodeWithText("Send 0.001 ETH").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 60_000)
        assertEquals(
            before + BigInteger("1000000000000000"), balanceWei(anvilAccount0),
        )
    }

    @Test
    fun aboveThresholdChallengeOneShotGrant() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()
        enableStepUp100()
        val before = balanceWei(anvilAccount0)

        driveSendToReviewConfirm(".1", "Send 0.1 ETH")
        // The challenge blocks the signing.
        rule.waitUntilExactlyOneExists(hasTestTag("stepup-password"), 30_000)
        rule.onNodeWithText(StepUpPolicy.DIALOG_PASSWORD_ONLY_LINE).assertExists()
        Thread.sleep(500)
        save("pr8-challenge-dialog.png")

        // Wrong password: signs nothing.
        rule.onNodeWithTag("stepup-password").performTextInput("wrong-password-9")
        rule.onNodeWithTag("stepup-verify-password").performClick()
        rule.waitUntilExactlyOneExists(hasText(StepUpPolicy.DIALOG_WRONG_PASSWORD), 15_000)
        Thread.sleep(500)
        save("pr8-challenge-wrong-password.png")
        assertEquals("wrong password must sign nothing", before, balanceWei(anvilAccount0))

        // Cancel: signs nothing, back at the review.
        rule.onNodeWithTag("stepup-cancel").performClick()
        rule.waitUntilExactlyOneExists(hasText("Send 0.1 ETH"), 15_000)
        assertEquals("cancel must sign nothing", before, balanceWei(anvilAccount0))

        // Complete the check: the grant lets the final
        // confirm land with NO second challenge.
        rule.onNodeWithText("Send 0.1 ETH").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("stepup-password"), 30_000)
        rule.onNodeWithTag("stepup-password").performTextInput("test-password-1")
        rule.onNodeWithTag("stepup-verify-password").performClick()
        rule.waitUntilExactlyOneExists(hasText("Send 0.1 ETH"), 20_000)
        rule.onNodeWithText("Send 0.1 ETH").performScrollTo().performClick()
        Thread.sleep(2_500)
        assertTrue("the fresh grant must not re-challenge", !challengePresent())
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 60_000)
        assertEquals(
            before + BigInteger("100000000000000000"), balanceWei(anvilAccount0),
        )
        rule.onNodeWithText("Done").performClick()
        Thread.sleep(1_500)

        // One-shot: a second above-threshold send
        // challenges AGAIN.
        driveSendToReviewConfirm(".1", "Send 0.1 ETH")
        rule.waitUntilExactlyOneExists(hasTestTag("stepup-password"), 30_000)
        Thread.sleep(500)
        save("pr8-challenge-second-send.png")
        rule.onNodeWithTag("stepup-cancel").performClick()
        assertEquals(
            "the cancelled second send must sign nothing",
            before + BigInteger("100000000000000000"), balanceWei(anvilAccount0),
        )
    }
}
