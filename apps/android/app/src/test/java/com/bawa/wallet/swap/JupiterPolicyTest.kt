package com.bawa.wallet.swap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * G24 pins: Jupiter quote parsing (the live lite-api /swap/v1
 * shape, captured 4 Dec 2026), the response-integrity check and
 * the shared impact bands.
 */
class JupiterPolicyTest {

    private val sol = "So11111111111111111111111111111111111111112"
    private val usdc = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

    private fun quoteJson(impact: String) = """
    {"inputMint":"$sol","inAmount":"100000000","outputMint":"$usdc","outAmount":"6972192",
     "otherAmountThreshold":"6937332","swapMode":"ExactIn","slippageBps":50,"platformFee":null,
     "priceImpactPct":"$impact",
     "routePlan":[{"swapInfo":{"ammKey":"8Wk2L1yDovBJifCN1o86X7g7pDcqLau39m6tEsJ9Sheh","label":"Deriverse",
        "inputMint":"$sol","outputMint":"$usdc","inAmount":"100000000","outAmount":"6972192"},
        "percent":100,"bps":null}],
     "contextSlot":477120411,"timeTaken":0.01}
    """.trimIndent()

    private fun parse(impact: String) =
        JupiterClient.parseQuote(Json.parseToJsonElement(quoteJson(impact)).jsonObject)

    @Test
    fun parseQuote_liveShape() {
        val quote = parse("0")
        assertEquals(sol, quote.inputMint)
        assertEquals(usdc, quote.outputMint)
        assertEquals(BigInteger("100000000"), quote.inAmount)
        assertEquals(BigInteger("6972192"), quote.outAmount)
        assertEquals(BigInteger("6937332"), quote.minReceived)
        assertEquals(50, quote.slippageBps)
        assertEquals(listOf("Deriverse"), quote.routeLabels)
        assertEquals(0, quote.priceImpactPct!!.signum())
    }

    @Test
    fun matchesRequest_exactOnly() {
        val quote = parse("0")
        assertTrue(JupiterPolicy.matchesRequest(quote, sol, usdc, BigInteger("100000000"), 50))
        assertFalse(JupiterPolicy.matchesRequest(quote, sol, usdc, BigInteger("999"), 50))
        assertFalse(JupiterPolicy.matchesRequest(quote, usdc, sol, BigInteger("100000000"), 50))
        // AUD-070: a quote whose slippageBps differs from the
        // requested tolerance is not a match, even when the
        // mints and amount are exact.
        assertFalse(JupiterPolicy.matchesRequest(quote, sol, usdc, BigInteger("100000000"), 100))
    }

    @Test
    fun impactBands_sharedWithEvmPath() {
        assertEquals(ImpactLevel.NONE, JupiterPolicy.impactLevel(parse("0.12")))
        assertEquals(ImpactLevel.WARN, JupiterPolicy.impactLevel(parse("7.5")))
        assertEquals(ImpactLevel.SEVERE, JupiterPolicy.impactLevel(parse("25")))
        assertEquals(ImpactLevel.FORBIDDEN, JupiterPolicy.impactLevel(parse("55")))
        // The B18 ceiling: 25% impact vs a 20% ceiling blocks; vs 30% it does not.
        assertTrue(JupiterPolicy.exceedsUserCeiling(parse("25"), 20))
        assertFalse(JupiterPolicy.exceedsUserCeiling(parse("25"), 30))
    }

    @Test
    fun blockhashAlive_boundary() {
        assertTrue(JupiterPolicy.blockhashAlive(1000, 1000))
        assertTrue(JupiterPolicy.blockhashAlive(1000, 999))
        assertFalse(JupiterPolicy.blockhashAlive(1000, 1001))
    }

    @Test
    fun parseQuote_failsClosedOnShapeDrift() {
        val broken = Json.parseToJsonElement("""{"inputMint":"$sol"}""").jsonObject
        try {
            JupiterClient.parseQuote(broken)
            org.junit.Assert.fail("a quote missing its amounts must not parse")
        } catch (e: IllegalStateException) {
            // expected: fail closed, never sign a malformed quote
        }
    }
}
