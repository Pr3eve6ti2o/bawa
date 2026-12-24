package com.bawa.wallet.swap

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G17: the worse-re-quote gate (GPT-04 §1.4, audit §1.4 W4).
 * "Worse" is judged on the figures the user is consenting to:
 * expected receive, minimum received, the comparable fee, and
 * the price-impact band. A fee is comparable only when both
 * quotes carry a gas figure; an unmeasurable fee never makes
 * a quote "worse" by itself.
 */
class QuoteDiffPolicyTest {

    private fun quote(
        toAmount: Long = 1000,
        toAmountMin: Long = 990,
        fromAmountUsd: String? = "100",
        toAmountUsd: String? = "99",
        gasCostUsd: String? = "1",
        feeCosts: List<FeeCost> = emptyList(),
    ) = SwapQuote(
        id = "q",
        tool = "lifi",
        fromChainId = 8453L,
        toChainId = 8453L,
        fromToken = "0x0000000000000000000000000000000000000000",
        toToken = "0xusdc",
        fromAmount = BigInteger("1000000000000000000"),
        toAmount = BigInteger.valueOf(toAmount),
        toAmountMin = BigInteger.valueOf(toAmountMin),
        approvalAddress = null,
        txTo = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
        txData = "0x",
        txValue = BigInteger.ZERO,
        txGasLimit = null,
        fromAmountUsd = fromAmountUsd?.let { BigDecimal(it) },
        toAmountUsd = toAmountUsd?.let { BigDecimal(it) },
        gasCostUsd = gasCostUsd?.let { BigDecimal(it) },
        feeCosts = feeCosts,
    )

    @Test
    fun lowerMinimumIsWorse() {
        assertTrue(QuoteDiffPolicy.isWorse(quote(), quote(toAmountMin = 980)))
    }

    @Test
    fun lowerExpectedReceiveIsWorse() {
        assertTrue(QuoteDiffPolicy.isWorse(quote(), quote(toAmount = 999, toAmountMin = 990)))
    }

    @Test
    fun higherComparableFeeIsWorse() {
        assertTrue(QuoteDiffPolicy.isWorse(quote(), quote(gasCostUsd = "2")))
    }

    @Test
    fun onTopFeesCountTowardTheComparableFee() {
        val fee = FeeCost(
            name = "Bridge fee",
            amount = null,
            tokenSymbol = null,
            tokenDecimals = 18,
            amountUsd = BigDecimal("3"),
            percentage = null,
            included = false,
        )
        assertTrue(QuoteDiffPolicy.isWorse(quote(), quote(feeCosts = listOf(fee))))
    }

    @Test
    fun includedFeesDoNotCount() {
        val fee = FeeCost(
            name = "Included fee",
            amount = null,
            tokenSymbol = null,
            tokenDecimals = 18,
            amountUsd = BigDecimal("3"),
            percentage = null,
            included = true,
        )
        assertFalse(QuoteDiffPolicy.isWorse(quote(), quote(feeCosts = listOf(fee))))
    }

    @Test
    fun feeIsIncomparableWhenEitherGasFigureMissing() {
        // Old quote has no gas figure: a higher fee on the new
        // quote alone cannot make it "worse".
        assertFalse(QuoteDiffPolicy.isWorse(quote(gasCostUsd = null), quote(gasCostUsd = "50")))
        assertFalse(QuoteDiffPolicy.isWorse(quote(gasCostUsd = "1"), quote(gasCostUsd = null)))
    }

    @Test
    fun worseImpactBandIsWorse() {
        // Same amounts, but the new quote's USD receive implies
        // a worse impact band (WARN -> SEVERE territory).
        val old = quote(fromAmountUsd = "100", toAmountUsd = "94")
        val new = quote(fromAmountUsd = "100", toAmountUsd = "85")
        assertTrue(QuoteDiffPolicy.isWorse(old, new))
    }

    @Test
    fun equalOrBetterAppliesDirectly() {
        assertFalse(QuoteDiffPolicy.isWorse(quote(), quote()))
        assertFalse(QuoteDiffPolicy.isWorse(quote(), quote(toAmount = 1001, toAmountMin = 995)))
        assertFalse(QuoteDiffPolicy.isWorse(quote(), quote(gasCostUsd = "0.5")))
    }

    @Test
    fun diffsListOnlyChangedFieldsInReviewOrder() {
        val diffs = QuoteDiffPolicy.diffs(
            old = quote(),
            new = quote(toAmount = 900, toAmountMin = 880, gasCostUsd = "2"),
            formatAmount = { "amt:$it" },
            formatFee = { "fee:$it" },
            formatImpact = { "imp:$it" },
        )
        assertEquals(listOf("You receive", "Minimum received", "Fees"), diffs.map { it.field })
        assertEquals("amt:1000", diffs[0].oldText)
        assertEquals("amt:900", diffs[0].newText)
    }

    @Test
    fun diffsEmptyWhenNothingChanged() {
        val diffs = QuoteDiffPolicy.diffs(
            old = quote(),
            new = quote(),
            formatAmount = { "amt:$it" },
            formatFee = { "fee:$it" },
            formatImpact = { "imp:$it" },
        )
        assertTrue(diffs.isEmpty())
    }
}
