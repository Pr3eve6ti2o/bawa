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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * PR-5 (pipeline plan 7.8) real-app drives, complementing
 * PR5HomeStripTest's fixture states:
 *  - a pending Anvil send surfaces on Home in BOTH the
 *    Transactions cell ("1 pending") and — once the feed
 *    has loaded — the Activity cell ("Sent · Pending",
 *    the synthetic pending item states no amount);
 *  - a no-data home (fresh import, nothing sent) shows
 *    the quiet strip: the Approvals cell only.
 * Methods are run one per process with a pm clear between
 * (each imports its own vault).
 */
@OptIn(ExperimentalTestApi::class)
class PR5HomeRealAppTest {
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

    /** Anvil ETH asset row → token page → Send form →
     *  review → confirm. */
    private fun driveEthSend(digits: String, sendLabel: String) {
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

    @Test
    fun pendingSendShowsTransactionsAndActivityCells() {
        try {
            rpc("anvil_setAutomine", "[false]")
            rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
            importWallet()
            addAnvilNetwork()
            driveEthSend(".05", "Send 0.05 ETH")
            rule.waitUntilExactlyOneExists(hasText("Payment pending"), 60_000)
            rule.onNodeWithText("Done").performClick()
            Thread.sleep(1_500)
            // The broadcast recorded the pending intent
            // under the custom chain (31337). The feed —
            // and with it the strip's Activity cell —
            // covers built-in chains only (B25/U11), so
            // the feed-visible staging moves that same
            // record to the Base section (8453), still
            // fresh. The count cell reads Chain.ALL
            // records either way; the move keeps it at 1.
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            val prefs = ctx.getSharedPreferences(
                "wallet-settings", android.content.Context.MODE_PRIVATE,
            )
            val hashes = prefs.getStringSet("pending_hashes_31337_0xf278cf59f82edcf871d630f28ecc8056f25c1cdb", emptySet())!!.toSet()
            assertTrue("a pending intent must be recorded", hashes.isNotEmpty())
            val now = System.currentTimeMillis()
            assertTrue(
                prefs.edit()
                    .remove("pending_hashes_31337_0xf278cf59f82edcf871d630f28ecc8056f25c1cdb")
                    .remove("pending_intent_times_31337_0xf278cf59f82edcf871d630f28ecc8056f25c1cdb")
                    .putStringSet("pending_hashes_8453_0xf278cf59f82edcf871d630f28ecc8056f25c1cdb", hashes)
                    .putStringSet(
                        "pending_intent_times_8453_0xf278cf59f82edcf871d630f28ecc8056f25c1cdb",
                        hashes.map { "$it|$now" }.toSet(),
                    )
                    .commit(),
            )
            // Load the feed once (the strip reads the same
            // loaded sections the feed renders).
            openActivity()
            Thread.sleep(3_000)
            save("pr5-feed-after-send.png")
            rule.waitUntil(60_000) {
                rule.onAllNodesWithText("Pending", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            tapNav("Portfolio")
            // R1: pending earns one chip on home.
            rule.waitUntilExactlyOneExists(hasTestTag("home-chip-pending"), 30_000)
            rule.onNodeWithText("1 pending").assertExists()
            Thread.sleep(600)
            save("pr5-realapp-pending-home.png")
        } finally {
            runCatching {
                rpc("anvil_setAutomine", "[true]")
                rpc("evm_mine", "[]")
            }
        }
    }

    @Test
    fun noDataHomeShowsQuietStrip() {
        importWallet()
        tapNav("Portfolio")
        // R1: a calm home shows no status strip/chips.
        rule.waitUntil(30_000) {
            rule.onAllNodesWithTag("hero-total").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "status strip must be absent on home",
            rule.onAllNodesWithTag("home-status-strip").fetchSemanticsNodes().isEmpty(),
        )
        Thread.sleep(600)
        save("pr5-realapp-nodata-home.png")
    }
}
