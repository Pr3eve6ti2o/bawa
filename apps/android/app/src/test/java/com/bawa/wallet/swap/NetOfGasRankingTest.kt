package com.bawa.wallet.swap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * CMP-02/R8 net-of-gas ranking proof over the existing
 * LI.FI route shape. The headline case is the shipped
 * gross ranking's blind spot: rankQuotes prefers the
 * higher gross output even when its gas makes the user
 * keep less; NetOfGasRanking must reverse that order.
 */
class NetOfGasRankingTest {

    private fun quote(
        id: String,
        toUsd: String?,
        gasUsd: String?,
        toAmountMin: Long = 1_000,
        feeCosts: List<FeeCost> = emptyList(),
    ): SwapQuote = SwapQuote(
        id = id,
        tool = "tool-$id",
        fromChainId = 8453,
        toChainId = 8453,
        fromToken = "0x0000000000000000000000000000000000000000",
        toToken = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913",
        fromAmount = BigInteger("10000000000000000"),
        toAmount = BigInteger.valueOf(toAmountMin + 100),
        toAmountMin = BigInteger.valueOf(toAmountMin),
        approvalAddress = SwapService.LIFI_DIAMOND,
        txTo = SwapService.LIFI_DIAMOND,
        txData = "0x12345678",
        txValue = BigInteger("10000000000000000"),
        txGasLimit = null,
        fromAmountUsd = BigDecimal("100"),
        toAmountUsd = toUsd?.let { BigDecimal(it) },
        gasCostUsd = gasUsd?.let { BigDecimal(it) },
        feeCosts = feeCosts,
    )

    private fun fee(usd: String?, included: Boolean): FeeCost = FeeCost(
        name = "Fee",
        tokenSymbol = "USDC",
        amount = BigInteger.ONE,
        tokenDecimals = 6,
        amountUsd = usd?.let { BigDecimal(it) },
        percentage = null,
        included = included,
    )

    @Test
    fun netSubtractsGasAndOnTopFeesButNotIncludedFees() {
        val q = quote(
            "a", toUsd = "100.00", gasUsd = "2.00",
            feeCosts = listOf(fee("0.50", included = false), fee("9.99", included = true)),
        )
        // 100 − 2 − 0.50; the included 9.99 is already in
        // the output and must not be subtracted again.
        assertEquals(0, BigDecimal("97.50").compareTo(NetOfGasRanking.netValueUsd(q)))
    }

    @Test
    fun netRankingReversesGrossRankingWhenGasEatsTheLead() {
        val grossBest = quote("gross", toUsd = "100.00", gasUsd = "2.00") // keeps 98.00
        val netBest = quote("net", toUsd = "99.50", gasUsd = "0.10") // keeps 99.40
        // Shipped behaviour, pinned as the contrast:
        assertEquals(
            listOf("gross", "net"),
            SwapService.rankQuotes(listOf(netBest, grossBest)).map { it.id },
        )
        assertEquals(
            listOf("net", "gross"),
            NetOfGasRanking.rank(listOf(grossBest, netBest)).map { it.id },
        )
        assertEquals("net", NetOfGasRanking.best(listOf(grossBest, netBest))?.id)
    }

    @Test
    fun unknownNetIsNullNeverZeroAndNeverBest() {
        assertNull(NetOfGasRanking.netValueUsd(quote("x", toUsd = null, gasUsd = "0.10")))
        assertNull(NetOfGasRanking.netValueUsd(quote("x", toUsd = "99", gasUsd = null)))
        // On-top fee without a USD value: partial sum refused.
        assertNull(
            NetOfGasRanking.netValueUsd(
                quote("x", toUsd = "99", gasUsd = "0.10", feeCosts = listOf(fee(null, false))),
            ),
        )
        // Included fee without USD value does not poison the net.
        val ok = quote("ok", toUsd = "99", gasUsd = "0.10", feeCosts = listOf(fee(null, true)))
        assertEquals(0, BigDecimal("98.90").compareTo(NetOfGasRanking.netValueUsd(ok)))
    }

    @Test
    fun unknownNetSortsAfterKnownAndIsNotShortfallDropped() {
        val known = quote("known", toUsd = "100", gasUsd = "1")
        val unknown = quote("unknown", toUsd = "500", gasUsd = null)
        val ranked = NetOfGasRanking.rank(listOf(unknown, known))
        assertEquals(listOf("known", "unknown"), ranked.map { it.id })
        assertEquals("known", NetOfGasRanking.best(listOf(unknown, known))?.id)
        assertNull(NetOfGasRanking.best(listOf(unknown)))
    }

    @Test
    fun shortfallRuleAppliesToNetExactlyHalfKeptBelowDropped() {
        val best = quote("best", toUsd = "101", gasUsd = "1") // net 100
        val half = quote("half", toUsd = "51", gasUsd = "1") // net 50, exactly half
        val below = quote("below", toUsd = "50.99", gasUsd = "1") // net 49.99
        assertEquals(
            listOf("best", "half"),
            NetOfGasRanking.rank(listOf(below, half, best)).map { it.id },
        )
    }

    @Test
    fun nonPositiveBestNetOrdersWithoutDropping() {
        val a = quote("a", toUsd = "1", gasUsd = "2") // net −1
        val b = quote("b", toUsd = "1", gasUsd = "5") // net −4
        assertEquals(
            listOf("a", "b"),
            NetOfGasRanking.rank(listOf(b, a)).map { it.id },
        )
    }

    @Test
    fun tiesBreakByMinimumReceivedThenInputOrderAndCapApplies() {
        val lowMin = quote("lowMin", toUsd = "100", gasUsd = "1", toAmountMin = 900)
        val highMin = quote("highMin", toUsd = "100", gasUsd = "1", toAmountMin = 950)
        assertEquals(
            listOf("highMin", "lowMin"),
            NetOfGasRanking.rank(listOf(lowMin, highMin)).map { it.id },
        )
        val many = (1..7).map { quote("q$it", toUsd = "${100 - it}", gasUsd = "0") }
        assertEquals(
            RouteSelectionPolicy.MAX_ROUTES_KEPT,
            NetOfGasRanking.rank(many).size,
        )
        assertEquals(7, NetOfGasRanking.rank(many, cap = 0).size)
    }
}
