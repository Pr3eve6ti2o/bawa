package com.bawa.wallet.swap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * DEEP-FIX swap pins: DL-200 (malformed quote numbers fail
 * as IllegalStateException), DL-202 (a malformed gasCosts
 * entry makes the total unknown), DL-203 (Custom slippage
 * invariant), DL-204 (secondsLeft bounds), DL-205 (CTA
 * reason ordering).
 */
class SwapDeepFixTest {

    private fun quoteJson(gasCosts: String, fromAmount: String = "1000"): kotlinx.serialization.json.JsonObject =
        Json.parseToJsonElement(
            """{
              "id": "q1", "tool": "lifi",
              "action": {"fromChainId": "1", "toChainId": "1", "fromAmount": "$fromAmount",
                         "fromToken": {"address": "0x0000000000000000000000000000000000000001"},
                         "toToken": {"address": "0x0000000000000000000000000000000000000002"}},
              "estimate": {"toAmount": "900", "toAmountMin": "890", "gasCosts": $gasCosts},
              "transactionRequest": {"to": "0x1231DEB6f5749EF6cE6943A275A1D3E7486F4EaE",
                                     "data": "0x", "value": "0", "gasLimit": "100000"}
            }""",
        ).jsonObject

    @Test
    fun malformedQuoteNumbersFailAsIllegalState() {
        assertThrows(IllegalStateException::class.java) {
            LifiClient.parseQuote(quoteJson("[]", fromAmount = "0x"))
        }
        assertThrows(IllegalStateException::class.java) {
            LifiClient.parseQuote(quoteJson("[]", fromAmount = "10.5"))
        }
        assertThrows(IllegalStateException::class.java) {
            LifiClient.parseQuote(quoteJson("[]", fromAmount = "0X10"))
        }
    }

    @Test
    fun malformedGasCostEntryMakesTheTotalUnknown() {
        val quote = LifiClient.parseQuote(
            quoteJson("""[{"amountUSD": "1.50"}, {"amountUSD": "not-a-number"}]"""),
        )
        assertNull(quote.gasCostUsd)
        val clean = LifiClient.parseQuote(
            quoteJson("""[{"amountUSD": "1.50"}, {"amountUSD": "0.50"}]"""),
        )
        assertEquals(0, java.math.BigDecimal("2.00").compareTo(clean.gasCostUsd))
    }

    @Test
    fun customSlippageCarriesItsInvariant() {
        assertThrows(IllegalArgumentException::class.java) {
            SlippagePolicy.Choice.Custom(Double.NaN)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SlippagePolicy.Choice.Custom(-0.01)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SlippagePolicy.Choice.Custom(0.75)
        }
        assertEquals("50", SlippagePolicy.percentText(SlippagePolicy.Choice.Custom(0.5)))
    }

    @Test
    fun secondsLeftNeverExceedsTheWindowAndRoundsUp() {
        assertEquals(30, QuoteFreshness.secondsLeft(-60_000))
        assertEquals(30, QuoteFreshness.secondsLeft(0))
        assertEquals(1, QuoteFreshness.secondsLeft(29_500))
        assertEquals(0, QuoteFreshness.secondsLeft(30_000))
        assertEquals(0, QuoteFreshness.secondsLeft(45_000))
    }

}
