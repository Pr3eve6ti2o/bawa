package com.bawa.wallet.swap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * AUD-003 (2026-12 re-audit): a quote whose price impact
 * cannot be computed is UNKNOWN and fails closed. Before the
 * fix, a null percent (LI.FI omitted the USD values, Jupiter
 * omitted priceImpactPct) flowed into ImpactLevel.NONE and
 * every impact gate — the ≥50% FORBIDDEN block, the bands,
 * the user ceiling — silently stayed off.
 */
class ImpactPolicyTest {

    @Test
    fun `a missing percent is unknown and blocks confirmation`() {
        assertTrue(ImpactPolicy.isUnknown(null))
        assertTrue(ImpactPolicy.confirmBlocked(null))
        // The exact pre-fix inputs: LI.FI without USD values and
        // a Jupiter quote without priceImpactPct both produce
        // a null percent.
        assertEquals(
            null,
            SwapService.priceImpactPercent(null, BigDecimal("50")),
        )
        assertEquals(
            null,
            SwapService.priceImpactPercent(BigDecimal("100"), null),
        )
        assertTrue(
            ImpactPolicy.confirmBlocked(
                SwapService.priceImpactPercent(null, BigDecimal("50")),
            ),
        )
    }

    @Test
    fun `any computed percent is known and not blocked by this rule`() {
        for (pct in listOf("0", "0.01", "4.9", "5", "25", "49.9", "50", "90")) {
            assertFalse(pct, ImpactPolicy.isUnknown(BigDecimal(pct)))
            assertFalse(pct, ImpactPolicy.confirmBlocked(BigDecimal(pct)))
        }
    }

    @Test
    fun `the bands still judge known percents exactly as before`() {
        // The fix must not move any existing band boundary.
        assertEquals(ImpactLevel.NONE, SwapService.impactLevel(BigDecimal("4.9")))
        assertEquals(ImpactLevel.WARN, SwapService.impactLevel(BigDecimal("5")))
        assertEquals(ImpactLevel.SEVERE, SwapService.impactLevel(BigDecimal("10")))
        assertEquals(ImpactLevel.FORBIDDEN, SwapService.impactLevel(BigDecimal("50")))
    }

    @Test
    fun `jupiter quotes without an impact field are unknown`() {
        // The G24 live shape with priceImpactPct simply absent:
        // parse succeeds (the field is nullable by design) and
        // the percent is null — the state that used to read as
        // ImpactLevel.NONE.
        val json = """
        {"inputMint":"So11111111111111111111111111111111111111112",
         "inAmount":"100000000",
         "outputMint":"EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
         "outAmount":"6972192","otherAmountThreshold":"6937332",
         "swapMode":"ExactIn","slippageBps":50,
         "routePlan":[{"swapInfo":{"label":"Deriverse"},"percent":100}]}
        """.trimIndent()
        val parsed = JupiterClient.parseQuote(
            kotlinx.serialization.json.Json.parseToJsonElement(json)
                .let { it as kotlinx.serialization.json.JsonObject },
        )
        assertEquals(null, parsed.priceImpactPct)
        assertTrue(ImpactPolicy.confirmBlocked(parsed.priceImpactPct))
    }
}
