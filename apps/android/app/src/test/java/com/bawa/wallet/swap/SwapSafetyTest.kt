package com.bawa.wallet.swap

import com.bawa.wallet.send.SendBlockedException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigInteger

class SwapSafetyTest {
    private val service = SwapService()
    private val emptyRaw = Json.parseToJsonElement("{}").jsonObject

    private val baseUsdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val nativeZero = "0x0000000000000000000000000000000000000000"
    private val amount = BigInteger("10000000000000000")

    // F5 (DL-219): shared fixture builder (SwapQuoteFixtures).
    private fun quote(
        txTo: String = SwapService.LIFI_DIAMOND,
        fromAmount: BigInteger = BigInteger("10000000000000000"),
        txValue: BigInteger = BigInteger("10000000000000000"),
        fromToken: String = "0x0000000000000000000000000000000000000000",
        toToken: String = baseUsdc,
        toChainId: Long = 8453,
        approvalAddress: String? = SwapService.LIFI_DIAMOND,
    ) = SwapQuoteFixtures.quote(
        txTo = txTo, fromAmount = fromAmount, txValue = txValue,
        fromToken = fromToken, toToken = toToken, toChainId = toChainId,
        approvalAddress = approvalAddress,
    )

    @Test
    fun diamondTargetPasses() {
        // DL-215: explicit observable postcondition + paired
        // mutation — a hollowed-out validateQuote fails the
        // mutation leg, not just the sibling blocked tests.
        val q = quote()
        service.validateQuote(q, nativeZero, amount, baseUsdc, 8453)
        org.junit.Assert.assertEquals(SwapService.LIFI_DIAMOND, q.txTo)
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                q.copy(txTo = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"),
                nativeZero, amount, baseUsdc, 8453,
            )
        }
    }

    @Test
    fun unknownRouterBlocked() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(txTo = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"),
                nativeZero,
                amount,
                baseUsdc,
                8453,
            )
        }
    }

    @Test
    fun amountMismatchBlocked() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(quote(), nativeZero, BigInteger("999"), baseUsdc, 8453)
        }
    }

    // AUD-028: the receive side is validated too — a response
    // returning a different token or destination chain than the
    // user requested is refused by the central check, not left
    // for the review screen's rendering to catch.
    @Test
    fun toTokenMismatchBlocked() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(toToken = "0x4200000000000000000000000000000000000042"),
                nativeZero,
                amount,
                baseUsdc,
                8453,
            )
        }
    }

    @Test
    fun toChainMismatchBlocked() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(toChainId = 1),
                nativeZero,
                amount,
                baseUsdc,
                8453,
            )
        }
    }

    @Test
    fun nativeToTokenAliasAccepted() {
        // The two native spellings (zero address / 0xEeee…) are
        // interchangeable on the receive side, as on the from side.
        val q = quote(toToken = "0xEeeeeEeeeEeEeeEeEeEeeEEEeeeeEeeeeeeeEEeE")
        service.validateQuote(q, nativeZero, amount, nativeZero, 8453)
        // DL-215 paired mutation: a non-native receive token
        // against a native request must still block.
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                q.copy(toToken = baseUsdc), nativeZero, amount, nativeZero, 8453,
            )
        }
    }

    @Test
    fun nativeValueMismatchBlocked() {
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(txValue = BigInteger("20000000000000000")),
                nativeZero,
                amount,
                baseUsdc,
                8453,
            )
        }
    }

    @Test
    fun approvalAddressTargetRefusedSinceB18() {
        // B15's rule allowed txTo == the quote's own approvalAddress.
        // B18 replaced it with the bundled contract policy: target and
        // spender are validated independently against SpenderPolicy,
        // and a self-declared router is NOT in it — refused even when
        // target and spender agree with each other. (Live evidence:
        // LI.FI always targets/approves the Diamond.)
        val customRouter = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote(txTo = customRouter, approvalAddress = customRouter),
                nativeZero,
                amount,
                baseUsdc,
                8453,
            )
        }
    }

    // AUD-069: the FORBIDDEN band is refused at the service
    // layer itself, not only by the Swap screen's state — any
    // caller of the execution path gets the same refusal.
    @Test
    fun forbiddenImpactBlockedAtTheServiceLayer() {
        val quote = quote().copy(
            fromAmountUsd = java.math.BigDecimal("100"),
            toAmountUsd = java.math.BigDecimal("40"),
        )
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(quote, nativeZero, amount, baseUsdc, 8453)
        }
    }

    @Test
    fun severeButNotForbiddenImpactPassesTheServiceLayer() {
        // 40% impact is SEVERE — the user-ceiling and review
        // layers judge it; the FORBIDDEN hard block does not.
        val quote = quote().copy(
            fromAmountUsd = java.math.BigDecimal("100"),
            toAmountUsd = java.math.BigDecimal("60"),
        )
        service.validateQuote(quote, nativeZero, amount, baseUsdc, 8453)
        // DL-215: pin the band this quote sits in, and the
        // paired mutation into FORBIDDEN territory blocks.
        org.junit.Assert.assertTrue(
            SwapService.priceImpactPercent(
                quote.fromAmountUsd, quote.toAmountUsd,
            )!!.compareTo(java.math.BigDecimal("40")) == 0,
        )
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                quote.copy(toAmountUsd = java.math.BigDecimal("1")),
                nativeZero, amount, baseUsdc, 8453,
            )
        }
    }

    @Test
    fun unknownUsdValuesDoNotTripTheForbiddenCheck() {
        // Null USD figures mean impact unknown — the confirm
        // path's ImpactPolicy fails closed on that separately
        // (AUD-003); validateQuote's hard block is for known
        // figures only, so the base fixture still validates.
        val q = quote()
        org.junit.Assert.assertNull(q.fromAmountUsd)
        service.validateQuote(q, nativeZero, amount, baseUsdc, 8453)
        // DL-215 paired mutation: known catastrophic figures block.
        assertThrows(SendBlockedException::class.java) {
            service.validateQuote(
                q.copy(
                    fromAmountUsd = java.math.BigDecimal("100"),
                    toAmountUsd = java.math.BigDecimal("1"),
                ),
                nativeZero, amount, baseUsdc, 8453,
            )
        }
    }
}
