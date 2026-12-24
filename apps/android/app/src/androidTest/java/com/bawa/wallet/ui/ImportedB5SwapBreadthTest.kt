package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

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

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bawa.wallet.MainActivity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.swap.LifiClient
import com.bawa.wallet.swap.SwapService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigInteger

/**
 * B5 (R8/R9): the multi-route swap surface, live.
 *
 *  1. The multi-route fetch itself: LI.FI's routes surface
 *     returns at least two executable quotes for Base
 *     ETH→USDC from the test account; every one passes the
 *     full validateQuote gate, targets the LI.FI Diamond,
 *     and the list comes back ranked best-first.
 *  2. The real app, over-balance guard: the test account
 *     holds 0 ETH on every built-in chain (probed live
 *     10 Dec 2026: all 31 natives + all 36 registry
 *     tokens), so entering 0.001 ETH must leave "Get quote"
 *     DISABLED with the "Insufficient token balance."
 *     reason and no fetch — this is the corrected form of
 *     the original test 2, which assumed a funded account
 *     and waited 90 s for a Routes section that could
 *     never appear (see the branch file: the disabled
 *     button still carries an OnClick action in this
 *     Compose version, so its performClick is a silent
 *     no-op and no quote is ever fetched). The real-app
 *     Routes drive (list → pick → diff → new selection)
 *     stays BLOCKED on a funded test account — the public
 *     test-mnemonic account needs a small mainnet funding,
 *     which is real funds and Bawa's call.
 */
@OptIn(ExperimentalTestApi::class)
class ImportedB5SwapBreadthTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun liveMultiRouteFetchRanksAndValidates() = runBlocking {
        val owner = KeyEngine.evmAddress(SeedMaterial(mnemonic), 0)
        val fromToken = "0x0000000000000000000000000000000000000000"
        val toToken = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913" // USDC on Base
        val amount = BigInteger("10000000000000000") // 0.01 ETH
        val quotes = LifiClient.getQuotes(
            fromChainId = Chain.BASE.chainId,
            toChainId = Chain.BASE.chainId,
            fromToken = fromToken,
            toToken = toToken,
            fromAmount = amount,
            fromAddress = owner,
            slippage = 0.005,
        )
        assertTrue("expected a multi-route surface, got ${quotes.size}", quotes.size >= 2)
        val service = SwapService()
        quotes.forEach { q ->
            // The full gate: integrity match + SpenderPolicy
            // + impact band + native-value checks.
            service.validateQuote(q, fromToken, amount, toToken, Chain.BASE.chainId)
            assertTrue(
                "route ${q.tool} must target the Diamond",
                q.txTo.equals(SwapService.LIFI_DIAMOND, ignoreCase = true),
            )
        }
        val usd = quotes.map { it.toAmountUsd }
        assertTrue("ranked quotes carry USD values", usd.all { it != null })
        assertTrue(
            "ranked descending by output value",
            usd.zipWithNext().all { (a, b) -> a!! >= b!! },
        )
    }

    /**
     * B5 fix (10 Dec 2026, harness bug — see the branch
     * file): the original version of this test entered
     * 0.001 ETH, tapped "Get quote" and waited 90 s for
     * the Routes section. It could never pass: the test
     * account holds 0 ETH, so the shipped over-balance
     * guard correctly disables "Get quote" — and this
     * Compose version keeps the OnClick action on a
     * disabled Button, so the tap is a silent no-op and
     * no fetch ever runs. This test pins that correct
     * behaviour instead: the amount enters, the guard
     * disables the button with its reason, the tap does
     * nothing, and no Routes section appears.
     */
    @Test
    fun realAppOverBalanceGuardDisablesQuote() {
        qaImport(rule)
        qaSleep(3_000)
        qaTapNav(rule, "Swap")
        qaSleep(2_000)
        if (rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            qaSleep(500)
            rule.onNodeWithTag("scam-gate-confirm").performClick()
            qaSleep(2_000)
        }
        // The premise: the default From asset is ETH with a
        // zero balance on the test account.
        rule.onNodeWithText("Balance: 0 ETH")
        // 0.001 of the default From asset via the keypad.
        listOf("keypad-0", "keypad-dot", "keypad-0", "keypad-0", "keypad-1").forEach { tag ->
            rule.onNodeWithTag(tag).performClick()
            qaSleep(250)
        }
        val hero = rule.onNodeWithTag("swap-amount-hero").fetchSemanticsNode()
        val heroText = runCatching { hero.config[SemanticsProperties.Text].joinToString("") }.getOrNull() ?: ""
        assertTrue("amount hero must show 0.001, got '$heroText'", heroText.contains("0.001"))
        // The shipped guard: over-balance disables Get quote.
        val getQuote = rule.onNodeWithText("Not enough balance").fetchSemanticsNode()
        assertTrue(
            "Get quote must be disabled for an over-balance amount",
            getQuote.config.contains(SemanticsProperties.Disabled),
        )
        // R1: the blocker is the button label itself.
        rule.onNodeWithText("Not enough balance").assertExists()
        // Scroll the CTA into view for the capture's
        // evidence value: the disabled button + reason.
        rule.onNodeWithText("Not enough balance").performScrollTo()
        qaSleep(800)
        qaSave(rule, "upstream-b5-swap-insufficient-balance.png")
        // The trap this test used to fall into: tapping the
        // disabled button neither throws nor fetches — assert
        // the screen is unchanged afterwards.
        rule.onNodeWithText("Not enough balance").performClick()
        qaSleep(3_000)
        assertTrue(
            "no Routes section may appear without a quote",
            rule.onAllNodesWithText("Routes").fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            "no route rows may appear without a quote",
            rule.onAllNodesWithTag("swap-routes").fetchSemanticsNodes().isEmpty(),
        )
    }
}
