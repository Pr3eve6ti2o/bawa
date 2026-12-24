package com.bawa.wallet.swap

import com.bawa.wallet.send.SendBlockedException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * B18: route-path + fee-cost parsing from a REAL recorded LI.FI quote
 * (Base ETH→USDC, fetched live 1 Dec 2026), the fee netting rule, the
 * bundled contract policy, the freshness state machine, the user
 * ceiling boundary, and Upstream's ranking rule.
 */
class SwapB18Test {

    private fun fixtureText(): String =
        javaClass.getResourceAsStream("/lifi-quote-base-eth-usdc.json")!!
            .bufferedReader().readText()

    private fun fixtureQuote(): SwapQuote =
        LifiClient.parseQuote(Json.parseToJsonElement(fixtureText()).jsonObject)

    // ---- Route path ---------------------------------------------------

    @Test
    fun routeStepsParsedFromRealQuote() {
        val q = fixtureQuote()
        assertEquals("Fly", q.toolDisplayName)
        assertEquals(2, q.routeSteps.size)
        val fee = q.routeSteps[0]
        assertEquals("protocol", fee.type)
        assertEquals("Integrator Fee", fee.toolName)
        assertEquals("ETH", fee.fromSymbol)
        assertEquals("ETH", fee.toSymbol)
        val swap = q.routeSteps[1]
        assertEquals("swap", swap.type)
        assertEquals("Fly", swap.toolName)
        assertEquals("ETH", swap.fromSymbol)
        assertEquals("USDC", swap.toSymbol)
        assertEquals(8453L, swap.fromChainId)
    }

    // ---- Fee costs + the netting rule ---------------------------------

    @Test
    fun feeCostsParsedAndIncludedFeesNeverAdded() {
        val q = fixtureQuote()
        assertEquals(1, q.feeCosts.size)
        val fc = q.feeCosts[0]
        assertEquals("LIFI Fixed Fee", fc.name)
        assertEquals("ETH", fc.tokenSymbol)
        assertEquals(BigInteger("25000000000000"), fc.amount)
        assertEquals(BigDecimal("0.0427"), fc.amountUsd)
        assertEquals(0, BigDecimal("0.0025").compareTo(fc.percentage))
        assertTrue("the recorded fee is included in the quote", fc.included)
        // Netting: an included fee contributes NOTHING to on-top cost.
        assertEquals(0, BigDecimal.ZERO.compareTo(q.feesOnTopUsd()))
    }

    @Test
    fun feeCostsOnTopCountedWhenNotIncluded() {
        val flipped = fixtureText().replace("\"included\":true", "\"included\":false")
        assertTrue("fixture flip must apply", flipped != fixtureText())
        val q = LifiClient.parseQuote(Json.parseToJsonElement(flipped).jsonObject)
        assertFalse(q.feeCosts[0].included)
        assertEquals(0, BigDecimal("0.0427").compareTo(q.feesOnTopUsd()))
    }

    // ---- Contract policy ------------------------------------------------

    @Test
    fun policyAllowsDiamondTargetAndSpender() {
        val r = SpenderPolicy.check(8453, SwapService.LIFI_DIAMOND, SwapService.LIFI_DIAMOND)
        assertEquals(SpenderPolicy.Result.Allowed, r)
        assertEquals("LI.FI Diamond", SpenderPolicy.nameFor(8453, SwapService.LIFI_DIAMOND))
        assertTrue(SpenderPolicy.isKnownSpender(8453, SwapService.LIFI_DIAMOND))
    }

    @Test
    fun policyValidatesTargetAndSpenderIndependently() {
        val rogue = "0x00000000000000000000000000000000DeaDBeef"
        val badTarget = SpenderPolicy.check(8453, rogue, SwapService.LIFI_DIAMOND)
        assertTrue(badTarget is SpenderPolicy.Result.Refused)
        assertTrue((badTarget as SpenderPolicy.Result.Refused).reason.contains(rogue))
        val badSpender = SpenderPolicy.check(8453, SwapService.LIFI_DIAMOND, rogue)
        assertTrue(badSpender is SpenderPolicy.Result.Refused)
        assertTrue((badSpender as SpenderPolicy.Result.Refused).reason.contains("spender"))
    }

    @Test
    fun policyFailsClosedOnUnknownChain() {
        val r = SpenderPolicy.check(999_999, SwapService.LIFI_DIAMOND, SwapService.LIFI_DIAMOND)
        assertTrue(r is SpenderPolicy.Result.Refused)
    }

    @Test
    fun validateQuoteRefusesOutOfPolicyTarget() {
        val q = fixtureQuote()
        // AUD-028: validateQuote also takes the requested receive
        // token + destination chain; the fixture's own values are
        // the request it was recorded from.
        SwapService().validateQuote(q, q.fromToken, q.fromAmount, q.toToken, q.toChainId) // recorded quote passes
        val rogue = q.copy(txTo = "0x00000000000000000000000000000000DeaDBeef")
        val ex = assertThrows(SendBlockedException::class.java) {
            SwapService().validateQuote(rogue, rogue.fromToken, rogue.fromAmount, rogue.toToken, rogue.toChainId)
        }
        assertTrue(ex.message!!.contains("not in the contract policy"))
    }

    // ---- Freshness state machine ----------------------------------------

    @Test
    fun freshnessBoundaries() {
        assertEquals(QuoteFreshness.State.FRESH, QuoteFreshness.state(-5_000))
        assertEquals(QuoteFreshness.State.FRESH, QuoteFreshness.state(0))
        assertEquals(QuoteFreshness.State.FRESH, QuoteFreshness.state(26_999))
        assertEquals(QuoteFreshness.State.BUFFER, QuoteFreshness.state(27_000))
        assertEquals(QuoteFreshness.State.BUFFER, QuoteFreshness.state(29_999))
        assertEquals(QuoteFreshness.State.EXPIRED, QuoteFreshness.state(30_000))
        assertEquals(QuoteFreshness.State.EXPIRED, QuoteFreshness.state(90_000))
        assertEquals(30, QuoteFreshness.secondsLeft(0))
        assertEquals(0, QuoteFreshness.secondsLeft(31_000))
    }

    // ---- User ceiling -----------------------------------------------------

    @Test
    fun ceilingBoundaryIsStrictlyAbove() {
        assertFalse(SwapService.exceedsUserCeiling(BigDecimal("30"), 30))
        assertTrue(SwapService.exceedsUserCeiling(BigDecimal("30.1"), 30))
        assertFalse(SwapService.exceedsUserCeiling(BigDecimal("10"), 10))
        assertTrue(SwapService.exceedsUserCeiling(BigDecimal("10.01"), 10))
        assertFalse(SwapService.exceedsUserCeiling(null, 30))
        assertFalse(SwapService.exceedsUserCeiling(BigDecimal("49.9"), 50))
    }

    // ---- Upstream ranking rule ---------------------------------------------------

    @Test
    fun rankingDropsStrictlyBelowHalfOfBestKeepsExactlyHalf() {
        val base = fixtureQuote()
        fun q(id: String, usd: String) = base.copy(id = id, toAmountUsd = BigDecimal(usd))
        val ranked = SwapService.rankQuotes(
            listOf(q("a", "49.9"), q("b", "100"), q("c", "50"), q("d", "80")),
        )
        // descending by value; 49.9 dropped (< 50% of best); exactly-half kept
        assertEquals(listOf("b", "d", "c"), ranked.map { it.id })
    }

    @Test
    fun rankingIsStableForEqualOutputs() {
        val base = fixtureQuote()
        fun q(id: String) = base.copy(id = id, toAmountUsd = BigDecimal("100"))
        val ranked = SwapService.rankQuotes(listOf(q("first"), q("second"), q("third")))
        assertEquals(listOf("first", "second", "third"), ranked.map { it.id })
    }
    @Test
    fun absentGasCostsMeanAnUnknownFeeNotZero() {
        // AUD-067: with no gasCosts entries the quote's gas
        // cost is null (unknown) — the fold used to produce
        // ZERO, a fee figure that was never known, which the
        // quote-diff policy then compared against.
        val root = Json.parseToJsonElement(fixtureText()).jsonObject
        val estimate = root["estimate"]!!.jsonObject
        val stripped = kotlinx.serialization.json.JsonObject(
            root.toMutableMap().apply {
                put(
                    "estimate",
                    kotlinx.serialization.json.JsonObject(
                        estimate.toMutableMap().apply { remove("gasCosts") },
                    ),
                )
            },
        )
        assertEquals(null, LifiClient.parseQuote(stripped).gasCostUsd)
        // The recorded quote's own gas cost still parses.
        assertTrue(fixtureQuote().gasCostUsd != null)
    }

    // ---- BUGFIX B1 (WB-22): integrator-fee disclosure ----

    @Test
    fun integratorFeeParsedFromFeeSplitAndDisclosedAsNone() {
        // The recorded quote's feeSplit.integratorFee is "0" —
        // parsed, and the disclosure line states none on the
        // quote's own evidence.
        val q = fixtureQuote()
        assertEquals(BigInteger.ZERO, q.feeCosts[0].integratorFeeAmount)
        assertEquals(BigInteger("25000000000000"), q.feeCosts[0].lifiFeeAmount)
        assertEquals(
            IntegratorFeePolicy.Disclosure.None,
            IntegratorFeePolicy.disclosure(q.feeCosts),
        )
        assertEquals(
            "Integrator fee: none — this wallet adds no fee to the swap.",
            IntegratorFeePolicy.line(q.feeCosts) { "unused" },
        )
        assertEquals(
            "Integrator fee: none — this wallet adds no fee to the swap.",
            IntegratorFeePolicy.line(emptyList()) { "unused" },
        )
    }

    @Test
    fun chargedIntegratorFeeIsDisclosedWithAmount() {
        val charged = fixtureText().replace(
            "\"integratorFee\":\"0\"", "\"integratorFee\":\"10000000000000\"",
        )
        assertTrue("fixture flip must apply", charged != fixtureText())
        val q = LifiClient.parseQuote(Json.parseToJsonElement(charged).jsonObject)
        assertEquals(BigInteger("10000000000000"), q.feeCosts[0].integratorFeeAmount)
        assertTrue(
            IntegratorFeePolicy.disclosure(q.feeCosts)
                is IntegratorFeePolicy.Disclosure.Charged,
        )
        assertEquals(
            "Integrator fee: 0.00001 ETH · included in the quote",
            IntegratorFeePolicy.line(q.feeCosts) { "0.00001 ETH" },
        )
    }

    @Test
    fun missingFeeSplitDisclosesNotStatedNeverNone() {
        val fee = FeeCost(
            name = "Some Fee", tokenSymbol = "ETH", amount = BigInteger.ONE,
            tokenDecimals = 18, amountUsd = null, percentage = null,
            included = true,
        )
        assertEquals(
            IntegratorFeePolicy.Disclosure.NotStated,
            IntegratorFeePolicy.disclosure(listOf(fee)),
        )
        assertEquals(
            "Integrator fee: not stated in this quote.",
            IntegratorFeePolicy.line(listOf(fee)) { "unused" },
        )
    }
}
