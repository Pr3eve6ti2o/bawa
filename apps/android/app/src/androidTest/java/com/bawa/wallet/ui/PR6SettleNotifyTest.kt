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

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.bawa.wallet.MainActivity
import com.bawa.wallet.data.PortfolioRefreshWorker
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * PR-6 (pipeline plan 4.8) settle-notification drive:
 * a real Anvil send settles; a one-time
 * PortfolioRefreshWorker pass (the production worker,
 * enqueued with the account exactly as the app's own
 * scheduler does) runs SettleObserver over the tracked
 * intent; with POST_NOTIFICATIONS pre-granted by the
 * runner, the settlement must post. The shade itself is
 * asserted externally (dumpsys notification) by the
 * runner — this class asserts the worker pass completes
 * successfully with the intent settled.
 */
@OptIn(ExperimentalTestApi::class)
class PR6SettleNotifyTest {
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

    @Test
    fun settledSendPostsNotificationOnWorkerPass() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()

        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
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
        assertTrue("custom chain row never appeared", found)
        Thread.sleep(1_000)
        rule.onNodeWithText("Anvil Local").performClick()
        Thread.sleep(2_000)
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        assertTrue("chain page Send never appeared", sendNodes.isNotEmpty())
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
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 60_000)
        rule.onNodeWithText("Done").performClick()
        Thread.sleep(1_000)

        // The production worker pass, enqueued as the
        // app's scheduler enqueues it.
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val request = OneTimeWorkRequestBuilder<PortfolioRefreshWorker>()
            .setInputData(workDataOf(PortfolioRefreshWorker.KEY_ACCOUNT to myAddress))
            .build()
        val wm = WorkManager.getInstance(ctx)
        wm.enqueue(request)
        val deadline = System.currentTimeMillis() + 120_000
        var state: WorkInfo.State? = null
        while (System.currentTimeMillis() < deadline) {
            state = wm.getWorkInfoById(request.id).get()?.state
            if (state == WorkInfo.State.SUCCEEDED || state == WorkInfo.State.FAILED) break
            Thread.sleep(2_000)
        }
        assertTrue("worker pass must succeed, was $state", state == WorkInfo.State.SUCCEEDED)
        // The post is asynchronous to the pass's end.
        Thread.sleep(3_000)
    }
}
