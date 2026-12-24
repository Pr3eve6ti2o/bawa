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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * UI2-4 (AUD-093): the Send recipient paste affordance, real
 * app. The design claim under test is BY CONSTRUCTION: the
 * paste button writes into the same `recipient` state the
 * field's typing writes, so the checks that consume that
 * state cannot tell pasted input from typed input. Each leg
 * therefore drives the REAL form with the system clipboard
 * set by the test process (same UID as the app under test)
 * and asserts the downstream surface a typed lookalike
 * produces:
 *
 *  1. pasted one-end lookalike of a contact → the form's
 *     live one-end banner;
 *  2. pasted both-ends lookalike → the poisoning takeover
 *     at Review, Continue gated by its acknowledgement;
 *  3. pasted plain valid address → the Review stage;
 *  4. pasted garbage → the form's existing validation error;
 *  5. empty clipboard → no-op (a typed recipient survives);
 *  6. pasted ENS name → normal resolution into the Review
 *     stage (live mainnet, the B21-proven route).
 *
 * The poisoning corpus is seeded through the product's own
 * surface: a contact added in More → Contacts (the
 * corpus is the address book + confirmed OUT history).
 * One continuous flow — real-app classes share wallet state
 * across methods, so the legs run in sequence in one test.
 * Captures land in the app's external files dir as
 * ui2-paste-*.png (the verification stage pulls them into
 * tourUI2/).
 */
@OptIn(ExperimentalTestApi::class)
class UI2PasteRealAppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val myAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val anvilAccount1 = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
    private val rpcUrl = "http://10.0.2.2:8545"

    // The G14 classifier fixtures: `reference` is the
    // contact's address; the lookalikes share its first-4 /
    // last-4 hex exactly as Poisoning's ends rule reads them.
    private val reference = "0x1234" + "aa".repeat(16) + "cdef"
    private val bothEnds = "0x1234" + "bb".repeat(16) + "cdef"
    private val oneEnd = "0x1234" + "bb".repeat(16) + "9999"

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

    private fun setClipboard(text: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ui2-4-paste", text))
    }

    /** The recipient field's current text — the field is the
     *  form's only set-text node. Its content lives in the
     *  EditableText property (the Text property carries the
     *  field's label on this Material3 field). */
    private fun fieldText(): String {
        val node = rule.onNode(hasSetTextAction()).fetchSemanticsNode()
        return node.config[SemanticsProperties.EditableText].text
    }

    private fun clearField() {
        rule.onNode(hasSetTextAction()).performTextReplacement("")
    }

    private fun tapPaste() {
        rule.onNodeWithTag("send-paste").performScrollTo()
        rule.onNodeWithTag("send-paste").performClick()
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

    private fun addAnvilNetwork() {
        // Current IA: More -> Settings -> Networks hub row.
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-settings"), 10_000)
        rule.onNodeWithTag("more-settings").performScrollTo()
        rule.onNodeWithTag("more-settings").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performScrollTo()
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("net-name"), 10_000)
        // The "Built in" directory sits behind the intro
        // expander now (QA-015); expand it if present.
        if (rule.onAllNodesWithTag("networks-intro-details")
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            rule.onNodeWithTag("networks-intro-details").performClick()
        }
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

    private fun addReferenceContact() {
        // Current IA: Contacts live in More only (VA-31).
        // From the Networks sub-screen the bottom nav is
        // still composed (Settings is a tab root), so the
        // More tab leaves the sub-screen directly.
        tapNav("More")
        rule.waitUntilExactlyOneExists(hasTestTag("more-contacts"), 10_000)
        rule.onNodeWithTag("more-contacts").performScrollTo()
        rule.onNodeWithTag("more-contacts").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("contact-add"), 10_000)
        rule.onNodeWithTag("contact-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Add contact"), 10_000)
        rule.onNodeWithTag("contact-name-field").performTextInput("Fixture")
        rule.onNodeWithTag("contact-address-field-0").performTextInput(reference)
        rule.onNodeWithTag("contact-save").performClick()
        rule.waitUntilExactlyOneExists(hasText("Fixture"), 10_000)
    }

    private fun openSendForm() {
        // Contacts is an overlay (no bottom nav): leave it
        // first, then Home is the current Portfolio tab.
        rule.onNodeWithContentDescription("Back").performClick()
        tapNav("Home")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        Thread.sleep(4_000)
        var foundRow = rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()
        var scrollTries = 0
        while (!foundRow && scrollTries < 6) {
            val scrollables = rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(hasScrollAction())[i]
                        .performScrollToNode(hasText("Anvil Local"))
                }
                if (rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()) {
                    foundRow = true
                    break
                }
            }
            scrollTries++
        }
        rule.onNodeWithText("Anvil Local").performClick()
        Thread.sleep(2_000)
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        val sendIndex = sendNodes.indices.minByOrNull { sendNodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Send")[sendIndex].performClick()
        Thread.sleep(1_500)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasTestTag("send-paste"), 15_000)
    }

    private fun enterPointOne() {
        rule.onNodeWithTag("keypad-dot").performScrollTo()
        rule.onNodeWithTag("keypad-dot").performClick()
        rule.onNodeWithTag("keypad-1").performClick()
    }

    private fun tapReview() {
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
    }

    @Test
    fun pasteFlowsThroughEveryCheckTypedInputDoes() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()
        addReferenceContact()
        openSendForm()

        // Leg 1 — one-end lookalike: the form's LIVE banner
        // classifies the pasted state, no Review tap needed.
        setClipboard(oneEnd)
        tapPaste()
        assertEquals(oneEnd, fieldText())
        rule.waitUntilExactlyOneExists(
            hasText("Part of this address looks familiar"), 10_000,
        )
        save("ui2-paste-one-end.png")

        // Leg 2 — both-ends lookalike: Review diverts to the
        // poisoning takeover, its Continue ack-gated.
        clearField()
        setClipboard(bothEnds)
        tapPaste()
        assertEquals(bothEnds, fieldText())
        enterPointOne()
        tapReview()
        rule.waitUntilExactlyOneExists(
            hasText("Similar address, not the same"), 15_000,
        )
        rule.onNodeWithTag("poisoning-continue").assertIsNotEnabled()
        save("ui2-paste-takeover.png")
        rule.onNodeWithText("Edit address").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("send-paste"), 10_000)

        // Leg 3 — a plain valid address proceeds to the same
        // Review stage typed input reaches.
        clearField()
        setClipboard(anvilAccount1)
        tapPaste()
        assertEquals(anvilAccount1, fieldText())
        tapReview()
        rule.waitUntilExactlyOneExists(hasTestTag("address-block"), 60_000)
        save("ui2-paste-review.png")
        rule.onNodeWithText("Back").performScrollTo()
        rule.onNodeWithText("Back").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("send-paste"), 10_000)

        // Leg 4 — garbage lands in the form's existing
        // validation presentation (the pinned error string,
        // no paste-specific error exists).
        clearField()
        setClipboard("not an address")
        tapPaste()
        assertEquals("not an address", fieldText())
        tapReview()
        rule.waitUntilExactlyOneExists(
            hasText("Recipient is not a valid address or ENS name."), 10_000,
        )
        save("ui2-paste-garbage.png")

        // Leg 5 — an empty clipboard is a no-op: the field
        // keeps what leg 4 put there.
        setClipboard("")
        tapPaste()
        assertEquals("not an address", fieldText())

        // Leg 6 — an ENS name resolves normally (live
        // mainnet) and proceeds to the Review stage.
        clearField()
        setClipboard("vitalik.eth")
        tapPaste()
        assertEquals("vitalik.eth", fieldText())
        tapReview()
        rule.waitUntilExactlyOneExists(hasTestTag("address-block"), 60_000)
        save("ui2-paste-ens-review.png")
    }
}
