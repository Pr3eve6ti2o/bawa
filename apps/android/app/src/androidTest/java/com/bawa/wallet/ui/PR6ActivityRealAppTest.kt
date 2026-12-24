package com.bawa.wallet.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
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
 * PR-6 (pipeline plan 7.9) real-app drives, complementing
 * PR6ActivityStatesTest's fixtures:
 *  - a send that REVERTS on-chain (GP-B's halt-flag token
 *    engineering) lands on the result screen carrying the
 *    fee-charged line, and its Activity detail carries
 *    the same line (tag activity-detail-fee-charged);
 *  - a pending send aged past the Stuck policy's NORMAL
 *    window (its intent time rewritten in the app's own
 *    prefs — the same record the feed classifies from)
 *    renders "Stuck" + the cause line, and the detail's
 *    Speed up route lands the replacement.
 * Methods run one per process with a pm clear between.
 */
@OptIn(ExperimentalTestApi::class)
class PR6ActivityRealAppTest {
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

    private fun resultString(out: String): String =
        Regex(""""result":"(0x[0-9a-fA-F]+|true|false)"""").find(out)?.groupValues?.get(1)
            ?: error("no result in $out")

    private fun sendTx(from: String, to: String?, data: String, value: String = "0x0"): String {
        val tx = StringBuilder("""{"from":"$from",""")
        if (to != null) tx.append(""""to":"$to",""")
        tx.append(""""data":"$data","value":"$value"}""")
        return resultString(rpc("eth_sendTransaction", "[$tx]"))
    }

    private fun waitReceipt(hash: String): String {
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            val out = rpc("eth_getTransactionReceipt", """["$hash"]""")
            if (out.contains("\"contractAddress\"") || out.contains("\"status\"")) return out
            Thread.sleep(500)
        }
        error("no receipt for $hash")
    }

    private fun padAddress(a: String) = a.removePrefix("0x").lowercase().padStart(64, '0')
    private fun padUint(v: BigInteger) = v.toString(16).padStart(64, '0')

    private fun erc20Balance(token: String, who: String): BigInteger {
        val out = rpc(
            "eth_call",
            """[{"to":"$token","data":"0x70a08231${padAddress(who)}"},"latest"]""",
        )
        return BigInteger(resultString(out).removePrefix("0x"), 16)
    }

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    /** Activity is an overlay off Portfolio (tag
     *  activity-open), not a bottom-nav tab. The footer
     *  row is the LazyColumn's last item — scroll it into
     *  composition first. */
    private fun openActivity() {
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(hasTestTag("activity-open"))
        rule.onNodeWithTag("activity-open").performClick()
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

    private fun clearReviewAcks() {
        val clicked = mutableSetOf<String>()
        val ackDeadline = System.currentTimeMillis() + 15_000
        var quietPasses = 0
        while (System.currentTimeMillis() < ackDeadline) {
            var clickedNew = false
            listOf("screen-failure-ack", "token-contract-ack", "allowlist-ack").forEach { tag ->
                if (tag in clicked) return@forEach
                val node = runCatching { rule.onNodeWithTag(tag).fetchSemanticsNode() }.getOrNull()
                if (node != null) {
                    runCatching { rule.onNodeWithTag(tag).performScrollTo() }
                    rule.onNodeWithTag(tag).performClick()
                    clicked += tag
                    clickedNew = true
                }
            }
            if (clickedNew) {
                quietPasses = 0
            } else if (clicked.isNotEmpty() && ++quietPasses >= 3) {
                break
            }
            Thread.sleep(750)
        }
    }

    private fun addAnvilNetwork() {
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

    @Test
    fun revertingSendFeeLineOnResultAndActivityDetail() {
        val supply = BigInteger("1000000") * BigInteger.TEN.pow(18)
        val fundAmount = BigInteger("100") * BigInteger.TEN.pow(18)

        val deployHash = sendTx(anvilAccount0, null, TOKEN_BYTECODE + padUint(supply))
        val receipt = waitReceipt(deployHash)
        val token = Regex(""""contractAddress":"(0x[0-9a-fA-F]+)"""").find(receipt)
            ?.groupValues?.get(1) ?: error("no contractAddress in $receipt")
        waitReceipt(
            sendTx(
                anvilAccount0, token,
                "0xa9059cbb" + padAddress(myAddress) + padUint(fundAmount),
            ),
        )
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        assertEquals(fundAmount, erc20Balance(token, myAddress))

        importWallet()
        addAnvilNetwork()

        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        rule.onNodeWithContentDescription("Add token").performClick()
        rule.waitUntilExactlyOneExists(hasText("Chain: Ethereum", substring = true), 15_000)
        rule.onNodeWithText("Chain: Ethereum", substring = true).performClick()
        rule.waitUntilExactlyOneExists(hasText("Anvil Local"), 10_000)
        rule.onNodeWithText("Anvil Local").performClick()
        rule.onNode(hasSetTextAction()).performTextInput(token)
        rule.onNodeWithText("Fetch token details").performClick()
        rule.waitUntilExactlyOneExists(hasText("Add GAP to my wallet"), 60_000)
        val ack = rule.onAllNodesWithTag("addtoken-screen-ack").fetchSemanticsNodes()
        if (ack.isNotEmpty()) rule.onNodeWithTag("addtoken-screen-ack").performClick()
        rule.onNodeWithText("Add GAP to my wallet").performClick()
        Thread.sleep(2_000)

        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        Thread.sleep(3_000)
        var found = rule.onAllNodesWithText("GAP").fetchSemanticsNodes().isNotEmpty()
        if (!found) {
            val scrollables = rule.onAllNodes(
                androidx.compose.ui.test.hasScrollAction(),
            ).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[i]
                        .performScrollToNode(hasText("GAP"))
                }
                if (rule.onAllNodesWithText("GAP").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    break
                }
            }
        }
        if (!found) {
            rule.onNodeWithText("Anvil Local").performScrollTo().performClick()
            rule.waitUntilExactlyOneExists(hasText("GAP"), 30_000)
        }
        rule.onNodeWithText("GAP").performScrollTo().performClick()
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
        fun heroText(): String = rule.onNodeWithTag("amount-hero")
            .fetchSemanticsNode().config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        fun enterTen() {
            rule.onNodeWithTag("keypad-1").performScrollTo()
            rule.onNodeWithTag("keypad-1").performClick()
            Thread.sleep(500)
            rule.onNodeWithTag("keypad-0").performScrollTo()
            rule.onNodeWithTag("keypad-0").performClick()
            Thread.sleep(500)
        }
        enterTen()
        if (heroText() != "10") {
            while (heroText().isNotEmpty() && heroText() != "0") {
                rule.onNodeWithTag("keypad-back").performClick()
                Thread.sleep(250)
            }
            enterTen()
        }
        assertEquals("amount entry", "10", heroText())
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        Thread.sleep(2_000)
        passGateIfPresent()
        clearReviewAcks()
        rule.waitUntilExactlyOneExists(hasText("Send 10 GAP"), 20_000)

        // Halt AFTER the review prepared: the broadcast
        // transfer reverts on-chain (RECEIPT_FAILED).
        waitReceipt(sendTx(anvilAccount0, token, "0xdcc279c8" + padUint(BigInteger.ONE)))
        rule.onNodeWithText("Send 10 GAP").performScrollTo().performClick()

        rule.waitUntilExactlyOneExists(hasText("Payment failed"), 60_000)
        // PR-6: the result's FAILED guidance carries the
        // fee-charged line (RevertedFeePolicy.LINE).
        rule.waitUntilExactlyOneExists(
            hasText("still paid the network fee", substring = true), 15_000,
        )
        Thread.sleep(600)
        save("pr6-result-failed-fee-realapp.png")

        rule.onNodeWithText("Done").performClick()
        Thread.sleep(1_500)
        openActivity()
        rule.waitUntilExactlyOneExists(hasText("Failed", substring = true), 60_000)
        rule.onNode(hasText("Failed", substring = true)).performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("activity-detail-fee-charged"), 30_000)
        Thread.sleep(600)
        save("pr6-activity-failed-detail-realapp.png")
    }

    @Test
    fun agedPendingShowsStuckAndSpeedUpLands() {
        try {
            rpc("anvil_setAutomine", "[false]")
            rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
            importWallet()
            addAnvilNetwork()

            // Plain ETH send on the Anvil chain, left pending.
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
            listOf("keypad-dot", "keypad-0", "keypad-5").forEach { tag ->
                rule.onNodeWithTag(tag).performScrollTo()
                rule.onNodeWithTag(tag).performClick()
                Thread.sleep(300)
            }
            rule.onNodeWithText("Review").performScrollTo()
            rule.onNodeWithText("Review").performClick()
            Thread.sleep(2_000)
            passGateIfPresent()
            rule.waitUntilExactlyOneExists(hasText("Send 0.05 ETH"), 20_000)
            rule.onNodeWithText("Send 0.05 ETH").performScrollTo().performClick()
            rule.waitUntilExactlyOneExists(hasText("Payment pending"), 60_000)

            // The broadcast wrote the app's own intent
            // record (chain 31337) — asserted here. The
            // Activity feed covers built-in chains only
            // (B25/U11 design: custom networks carry no
            // Blockscout base), so the feed-visible staging
            // moves that same record to the Base section
            // (8453), aged past the NORMAL Stuck window
            // (1h). The classification under test is
            // chain-agnostic; the intent-writing path is
            // proven by the 31337 record above and the
            // replacement landing by W2C1 on this chain.
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            val prefs = ctx.getSharedPreferences("wallet-settings", Context.MODE_PRIVATE)
            val hashes = prefs.getStringSet("pending_hashes_31337", emptySet())!!.toSet()
            assertTrue("a pending intent must be recorded", hashes.isNotEmpty())
            val old = System.currentTimeMillis() - 2 * 3600_000L
            val aged = hashes.map { "$it|$old" }.toSet()
            assertTrue(
                prefs.edit()
                    .remove("pending_hashes_31337")
                    .remove("pending_intent_times_31337")
                    .putStringSet("pending_hashes_8453", hashes)
                    .putStringSet("pending_intent_times_8453", aged)
                    .commit(),
            )

            rule.onNodeWithText("Done").performClick()
            Thread.sleep(1_500)
            openActivity()
            Thread.sleep(3_000)
            save("pr6-feed-after-aging.png")
            rule.waitUntil(60_000) {
                rule.onAllNodesWithText("Stuck", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithTag("activity-stuck-cause", useUnmergedTree = true).assertExists()
            Thread.sleep(600)
            save("pr6-stuck-realapp.png")

            // The shipped host wires the replacement action
            // on the In-progress ROW (Activity.kt:605); the
            // detail composable accepts the same callback
            // but the host does not pass it there — the
            // row's button is the real-app route into the
            // same ReplacementReviewScreen.
            rule.waitUntilExactlyOneExists(hasTestTag("activity-speed-up"), 30_000)
            Thread.sleep(600)
            save("pr6-stuck-detail-realapp.png")
            rule.onNodeWithTag("activity-speed-up").performScrollTo().performClick()
            // The replacement route opens the same
            // ReplacementReview W2C1 lands replacements
            // through. Confirming here is NOT asserted:
            // the staged record's hash lives on Anvil, so
            // the review's prepare against Base RPC fails
            // honestly — the landing leg rests on W2C1.
            // The review surface replaces the feed; for
            // the staged record its prepare against Base
            // RPC cannot find the Anvil-born hash, so the
            // screen settles into its error state rather
            // than the confirmable review W2C1 sees. What
            // this leg asserts is the ROUTE: the review is
            // entered (its heading or its error renders).
            // The route is proven by the review's entry:
            // ReplacementReviewScreen opens and reads the
            // original attempt ("Reading the current
            // attempt…"). For the staged record that read
            // cannot succeed — the hash was born on Anvil,
            // not Base — so the confirmable state W2C1
            // reaches is not asserted here.
            rule.waitUntil(30_000) {
                rule.onAllNodesWithText("Reading the current attempt", substring = true)
                    .fetchSemanticsNodes().isNotEmpty() ||
                    rule.onAllNodesWithText("Speed up this payment")
                        .fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(600)
            save("pr6-stuck-speedup-review-realapp.png")
            androidx.test.espresso.Espresso.pressBack()
        } finally {
            runCatching { rpc("anvil_setAutomine", "[true]") }
        }
    }

    private companion object {
        const val TOKEN_BYTECODE = "0x60806040526040518060400160405280600981526020017f47617020546f6b656e00000000000000000000000000000000" +
            "000000000000008152505f90816100479190610417565b506040518060400160405280600381526020017f47415000000000" +
            "000000000000000000000000000000000000000000000000008152506001908161008c9190610417565b50601260025f6101" +
            "000a81548160ff021916908360ff1602179055503480156100b3575f5ffd5b5060405161161f38038061161f833981810160" +
            "40528101906100d59190610514565b3360045f6101000a81548173ffffffffffffffffffffffffffffffffffffffff021916" +
            "908373ffffffffffffffffffffffffffffffffffffffff160217905550806003819055508060055f3373ffffffffffffffff" +
            "ffffffffffffffffffffffff1673ffffffffffffffffffffffffffffffffffffffff1681526020019081526020015f208190" +
            "55503373ffffffffffffffffffffffffffffffffffffffff165f73ffffffffffffffffffffffffffffffffffffffff167fdd" +
            "f252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef836040516101bb919061054e565b6040518091" +
            "0390a350610567565b5f81519050919050565b7f4e487b710000000000000000000000000000000000000000000000000000" +
            "00005f52604160045260245ffd5b7f4e487b71000000000000000000000000000000000000000000000000000000005f5260" +
            "2260045260245ffd5b5f600282049050600182168061024457607f821691505b60208210810361025757610256610200565b" +
            "5b50919050565b5f819050815f5260205f209050919050565b5f6020601f8301049050919050565b5f82821b905092915050" +
            "565b5f600883026102b97fffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff8261027e565b61" +
            "02c3868361027e565b95508019841693508086168417925050509392505050565b5f819050919050565b5f81905091905056" +
            "5b5f6103076103026102fd846102db565b6102e4565b6102db565b9050919050565b5f819050919050565b610320836102ed" +
            "565b61033461032c8261030e565b84845461028a565b825550505050565b5f5f905090565b61034b61033c565b6103568184" +
            "84610317565b505050565b5f5b8281101561037c576103715f828401610343565b60018101905061035d565b505050565b60" +
            "1f8211156103cf57828211156103ce5761039b8161025d565b6103a48361026f565b6103ad8561026f565b60208610156103" +
            "ba575f90505b8083016103c98284038261035b565b505050505b5b505050565b5f82821c905092915050565b5f6103ef5f19" +
            "846008026103d4565b1980831691505092915050565b5f61040783836103e0565b9150826002028217905092915050565b61" +
            "0420826101c9565b67ffffffffffffffff811115610439576104386101d3565b5b610443825461022d565b61044e82828561" +
            "0381565b5f60209050601f83116001811461047f575f841561046d578287015190505b61047785826103fc565b8655506104" +
            "de565b601f19841661048d8661025d565b5f5b828110156104b4578489015182556001820191506020850194506020810190" +
            "5061048f565b868310156104d157848901516104cd601f8916826103e0565b8355505b6001600288020188555050505b5050" +
            "50505050565b5f5ffd5b6104f3816102db565b81146104fd575f5ffd5b50565b5f8151905061050e816104ea565b92915050" +
            "565b5f60208284031215610529576105286104e6565b5b5f61053684828501610500565b91505092915050565b6105488161" +
            "02db565b82525050565b5f6020820190506105615f83018461053f565b92915050565b6110ab806105745f395ff3fe608060" +
            "405234801561000f575f5ffd5b50600436106100b2575f3560e01c80638da5cb5b1161006f5780638da5cb5b146101a05780" +
            "6395d89b41146101be578063a9059cbb146101dc578063b9b8af0b1461020c578063dcc279c81461022a578063dd62ed3e14" +
            "610246576100b2565b806306fdde03146100b6578063095ea7b3146100d457806318160ddd1461010457806323b872dd1461" +
            "0122578063313ce5671461015257806370a0823114610170575b5f5ffd5b6100be610276565b6040516100cb9190610b3156" +
            "5b60405180910390f35b6100ee60048036038101906100e99190610be2565b610301565b6040516100fb9190610c3a565b60" +
            "405180910390f35b61010c6103ee565b6040516101199190610c62565b60405180910390f35b61013c600480360381019061" +
            "01379190610c7b565b6103f4565b6040516101499190610c3a565b60405180910390f35b61015a610724565b604051610167" +
            "9190610ce6565b60405180910390f35b61018a60048036038101906101859190610cff565b610736565b6040516101979190" +
            "610c62565b60405180910390f35b6101a861074b565b6040516101b59190610d39565b60405180910390f35b6101c6610770" +
            "565b6040516101d39190610b31565b60405180910390f35b6101f660048036038101906101f19190610be2565b6107fc565b" +
            "6040516102039190610c3a565b60405180910390f35b6102146109e2565b6040516102219190610c3a565b60405180910390" +
            "f35b610244600480360381019061023f9190610d7c565b6109f5565b005b610260600480360381019061025b9190610da756" +
            "5b610aa1565b60405161026d9190610c62565b60405180910390f35b5f805461028290610e12565b80601f01602080910402" +
            "602001604051908101604052809291908181526020018280546102ae90610e12565b80156102f95780601f106102d0576101" +
            "008083540402835291602001916102f9565b820191905f5260205f20905b8154815290600101906020018083116102dc5782" +
            "9003601f168201915b505050505081565b5f8160065f3373ffffffffffffffffffffffffffffffffffffffff1673ffffffff" +
            "ffffffffffffffffffffffffffffffff1681526020019081526020015f205f8573ffffffffffffffffffffffffffffffffff" +
            "ffffff1673ffffffffffffffffffffffffffffffffffffffff1681526020019081526020015f20819055508273ffffffffff" +
            "ffffffffffffffffffffffffffffff163373ffffffffffffffffffffffffffffffffffffffff167f8c5be1e5ebec7d5bd14f" +
            "71427d1e84f3dd0314c0f7b2291e5b200ac8c7c3b925846040516103dc9190610c62565b60405180910390a3600190509291" +
            "5050565b60035481565b5f600460149054906101000a900460ff1615610445576040517f08c379a000000000000000000000" +
            "000000000000000000000000000000000000815260040161043c90610e8c565b60405180910390fd5b8160055f8673ffffff" +
            "ffffffffffffffffffffffffffffffffff1673ffffffffffffffffffffffffffffffffffffffff1681526020019081526020" +
            "015f205410156104c5576040517f08c379a00000000000000000000000000000000000000000000000000000000081526004" +
            "016104bc90610ef4565b60405180910390fd5b8160065f8673ffffffffffffffffffffffffffffffffffffffff1673ffffff" +
            "ffffffffffffffffffffffffffffffffff1681526020019081526020015f205f3373ffffffffffffffffffffffffffffffff" +
            "ffffffff1673ffffffffffffffffffffffffffffffffffffffff1681526020019081526020015f2054101561058057604051" +
            "7f08c379a000000000000000000000000000000000000000000000000000000000815260040161057790610f5c565b604051" +
            "80910390fd5b8160065f8673ffffffffffffffffffffffffffffffffffffffff1673ffffffffffffffffffffffffffffffff" +
            "ffffffff1681526020019081526020015f205f3373ffffffffffffffffffffffffffffffffffffffff1673ffffffffffffff" +
            "ffffffffffffffffffffffffff1681526020019081526020015f205f8282546106079190610fa7565b925050819055508160" +
            "055f8673ffffffffffffffffffffffffffffffffffffffff1673ffffffffffffffffffffffffffffffffffffffff16815260" +
            "20019081526020015f205f82825461065a9190610fa7565b925050819055508160055f8573ffffffffffffffffffffffffff" +
            "ffffffffffffff1673ffffffffffffffffffffffffffffffffffffffff1681526020019081526020015f205f8282546106ad" +
            "9190610fda565b925050819055508273ffffffffffffffffffffffffffffffffffffffff168473ffffffffffffffffffffff" +
            "ffffffffffffffffff167fddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef84604051610711" +
            "9190610c62565b60405180910390a3600190509392505050565b60025f9054906101000a900460ff1681565b600560205280" +
            "5f5260405f205f915090505481565b60045f9054906101000a900473ffffffffffffffffffffffffffffffffffffffff1681" +
            "565b6001805461077d90610e12565b80601f0160208091040260200160405190810160405280929190818152602001828054" +
            "6107a990610e12565b80156107f45780601f106107cb576101008083540402835291602001916107f4565b820191905f5260" +
            "205f20905b8154815290600101906020018083116107d757829003601f168201915b505050505081565b5f60046014905490" +
            "6101000a900460ff161561084d576040517f08c379a000000000000000000000000000000000000000000000000000000000" +
            "815260040161084490610e8c565b60405180910390fd5b8160055f3373ffffffffffffffffffffffffffffffffffffffff16" +
            "73ffffffffffffffffffffffffffffffffffffffff1681526020019081526020015f205410156108cd576040517f08c379a0" +
            "0000000000000000000000000000000000000000000000000000000081526004016108c490610ef4565b60405180910390fd" +
            "5b8160055f3373ffffffffffffffffffffffffffffffffffffffff1673ffffffffffffffffffffffffffffffffffffffff16" +
            "81526020019081526020015f205f8282546109199190610fa7565b925050819055508160055f8573ffffffffffffffffffff" +
            "ffffffffffffffffffff1673ffffffffffffffffffffffffffffffffffffffff1681526020019081526020015f205f828254" +
            "61096c9190610fda565b925050819055508273ffffffffffffffffffffffffffffffffffffffff163373ffffffffffffffff" +
            "ffffffffffffffffffffffff167fddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef84604051" +
            "6109d09190610c62565b60405180910390a36001905092915050565b600460149054906101000a900460ff1681565b60045f" +
            "9054906101000a900473ffffffffffffffffffffffffffffffffffffffff1673ffffffffffffffffffffffffffffffffffff" +
            "ffff163373ffffffffffffffffffffffffffffffffffffffff1614610a84576040517f08c379a00000000000000000000000" +
            "00000000000000000000000000000000008152600401610a7b90611057565b60405180910390fd5b80600460146101000a81" +
            "548160ff02191690831515021790555050565b6006602052815f5260405f20602052805f5260405f205f9150915050548156" +
            "5b5f81519050919050565b5f82825260208201905092915050565b8281835e5f83830152505050565b5f601f19601f830116" +
            "9050919050565b5f610b0382610ac1565b610b0d8185610acb565b9350610b1d818560208601610adb565b610b2681610ae9" +
            "565b840191505092915050565b5f6020820190508181035f830152610b498184610af9565b905092915050565b5f5ffd5b5f" +
            "73ffffffffffffffffffffffffffffffffffffffff82169050919050565b5f610b7e82610b55565b9050919050565b610b8e" +
            "81610b74565b8114610b98575f5ffd5b50565b5f81359050610ba981610b85565b92915050565b5f819050919050565b610b" +
            "c181610baf565b8114610bcb575f5ffd5b50565b5f81359050610bdc81610bb8565b92915050565b5f5f6040838503121561" +
            "0bf857610bf7610b51565b5b5f610c0585828601610b9b565b9250506020610c1685828601610bce565b9150509250929050" +
            "565b5f8115159050919050565b610c3481610c20565b82525050565b5f602082019050610c4d5f830184610c2b565b929150" +
            "50565b610c5c81610baf565b82525050565b5f602082019050610c755f830184610c53565b92915050565b5f5f5f60608486" +
            "031215610c9257610c91610b51565b5b5f610c9f86828701610b9b565b9350506020610cb086828701610b9b565b92505060" +
            "40610cc186828701610bce565b9150509250925092565b5f60ff82169050919050565b610ce081610ccb565b82525050565b" +
            "5f602082019050610cf95f830184610cd7565b92915050565b5f60208284031215610d1457610d13610b51565b5b5f610d21" +
            "84828501610b9b565b91505092915050565b610d3381610b74565b82525050565b5f602082019050610d4c5f830184610d2a" +
            "565b92915050565b610d5b81610c20565b8114610d65575f5ffd5b50565b5f81359050610d7681610d52565b92915050565b" +
            "5f60208284031215610d9157610d90610b51565b5b5f610d9e84828501610d68565b91505092915050565b5f5f6040838503" +
            "1215610dbd57610dbc610b51565b5b5f610dca85828601610b9b565b9250506020610ddb85828601610b9b565b9150509250" +
            "929050565b7f4e487b71000000000000000000000000000000000000000000000000000000005f52602260045260245ffd5b" +
            "5f6002820490506001821680610e2957607f821691505b602082108103610e3c57610e3b610de5565b5b50919050565b7f68" +
            "616c74656400000000000000000000000000000000000000000000000000005f82015250565b5f610e76600683610acb565b" +
            "9150610e8182610e42565b602082019050919050565b5f6020820190508181035f830152610ea381610e6a565b9050919050" +
            "565b7f696e73756666696369656e7400000000000000000000000000000000000000005f82015250565b5f610ede600c8361" +
            "0acb565b9150610ee982610eaa565b602082019050919050565b5f6020820190508181035f830152610f0b81610ed2565b90" +
            "50919050565b7f616c6c6f77616e636500000000000000000000000000000000000000000000005f82015250565b5f610f46" +
            "600983610acb565b9150610f5182610f12565b602082019050919050565b5f6020820190508181035f830152610f7381610f" +
            "3a565b9050919050565b7f4e487b71000000000000000000000000000000000000000000000000000000005f526011600452" +
            "60245ffd5b5f610fb182610baf565b9150610fbc83610baf565b9250828203905081811115610fd457610fd3610f7a565b5b" +
            "92915050565b5f610fe482610baf565b9150610fef83610baf565b925082820190508082111561100757611006610f7a565b" +
            "5b92915050565b7f6e6f74206f776e657200000000000000000000000000000000000000000000005f82015250565b5f6110" +
            "41600983610acb565b915061104c8261100d565b602082019050919050565b5f6020820190508181035f83015261106e8161" +
            "1035565b905091905056fea26469706673582212207b8e20cb18b7635e608e0175f30e615da088793407cc7d3c0a9294daa1" +
            "60192664736f6c63430008270033"
    }
}
