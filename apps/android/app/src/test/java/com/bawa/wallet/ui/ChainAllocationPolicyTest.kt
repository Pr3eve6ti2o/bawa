package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * VR-2: the chain-allocation math behind the hero strip —
 * per-chain grouping, shares of the priced total, the
 * dominant chain, the strip's render rule, and the S1
 * suppression: while balances are hidden the policy returns
 * nothing at all, so no proportion can leak through any
 * consumer of the result.
 */
class ChainAllocationPolicyTest {

    private fun holding(chainId: Long, name: String, value: String?) =
        ChainAllocationPolicy.Holding(chainId, name, value?.let { BigDecimal(it) })

    private fun bd(text: String) = BigDecimal(text)

    @Test
    fun sharesSumToTheWholeForACleanFixture() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", "300"),
                holding(8453L, "Base", "100"),
                holding(-1L, "Bitcoin", "100"),
            ),
            hideBalances = false,
        )
        assertEquals(0, bd("500").compareTo(result.totalUsd))
        assertEquals(3, result.segments.size)
        // Sorted by value descending; the 100-value tie breaks
        // by chainId ascending (Bitcoin -1 before Base 8453).
        assertEquals(1L, result.segments[0].chainId)
        assertEquals(-1L, result.segments[1].chainId)
        assertEquals(8453L, result.segments[2].chainId)
        assertEquals(0, bd("0.6").compareTo(result.segments[0].share))
        assertEquals(0, bd("0.2").compareTo(result.segments[1].share))
        assertEquals(0, bd("0.2").compareTo(result.segments[2].share))
        val sum = result.segments.fold(BigDecimal.ZERO) { acc, s -> acc + s.share }
        assertEquals(0, BigDecimal.ONE.compareTo(sum))
        assertEquals(1L, result.dominantChainId)
    }

    @Test
    fun sharesSumWithinRoundingForThirds() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", "100"),
                holding(10L, "Optimism", "100"),
                holding(137L, "Polygon", "100"),
            ),
            hideBalances = false,
        )
        val sum = result.segments.fold(BigDecimal.ZERO) { acc, s -> acc + s.share }
        // 0.333333 x 3 = 0.999999 — the 6 dp shares may miss
        // the whole by at most one unit per segment.
        val drift = BigDecimal.ONE.subtract(sum).abs()
        assertTrue(drift <= BigDecimal("0.000003"))
    }

    @Test
    fun holdingsGroupByChainAndKeepTheFirstName() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", "50"),
                holding(1L, "Ethereum", "150"),
                holding(8453L, "Base", "100"),
            ),
            hideBalances = false,
        )
        assertEquals(2, result.segments.size)
        assertEquals(1L, result.segments[0].chainId)
        assertEquals("Ethereum", result.segments[0].name)
        assertEquals(0, bd("200").compareTo(result.segments[0].valueUsd))
        assertEquals(0, bd("300").compareTo(result.totalUsd))
    }

    @Test
    fun unpricedAndZeroHoldingsContributeNothing() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", null),
                holding(8453L, "Base", "0"),
                holding(10L, "Optimism", "25"),
            ),
            hideBalances = false,
        )
        assertEquals(1, result.segments.size)
        assertEquals(10L, result.segments[0].chainId)
        assertEquals(0, bd("25").compareTo(result.totalUsd))
    }

    @Test
    fun emptyPortfolioIsAbsent() {
        val result = ChainAllocationPolicy.compute(emptyList(), hideBalances = false)
        assertTrue(result.segments.isEmpty())
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalUsd))
        assertNull(result.dominantChainId)
        assertFalse(ChainAllocationPolicy.stripVisible(result, hideBalances = false))
    }

    @Test
    fun allUnpricedPortfolioIsAbsent() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", null),
                holding(-2L, "Solana", null),
            ),
            hideBalances = false,
        )
        assertTrue(result.segments.isEmpty())
        assertNull(result.dominantChainId)
        assertFalse(ChainAllocationPolicy.stripVisible(result, hideBalances = false))
    }

    @Test
    fun hiddenBalancesSuppressEverythingAtThePolicyLevel() {
        val holdings = listOf(
            holding(1L, "Ethereum", "900"),
            holding(-1L, "Bitcoin", "100"),
        )
        val result = ChainAllocationPolicy.compute(holdings, hideBalances = true)
        // No segments, no total, no dominant chain: nothing a
        // renderer could turn into a proportion or a ring.
        assertTrue(result.segments.isEmpty())
        assertEquals(0, BigDecimal.ZERO.compareTo(result.totalUsd))
        assertNull(result.dominantChainId)
        assertFalse(ChainAllocationPolicy.stripVisible(result, hideBalances = true))
    }

    @Test
    fun singleChainIsOneHundredPercentButDrawsNoStrip() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", "42"),
                holding(1L, "Ethereum", "8"),
            ),
            hideBalances = false,
        )
        assertEquals(1, result.segments.size)
        assertEquals(0, BigDecimal.ONE.compareTo(result.segments[0].share))
        assertEquals(1L, result.dominantChainId)
        // The strip's rule needs >= 2 chains with value; a
        // single-chain portfolio gets no bar.
        assertFalse(ChainAllocationPolicy.stripVisible(result, hideBalances = false))
    }

    @Test
    fun stripIsVisibleForTwoChainsWithValue() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(1L, "Ethereum", "10"),
                holding(-2L, "Solana", "5"),
            ),
            hideBalances = false,
        )
        assertTrue(ChainAllocationPolicy.stripVisible(result, hideBalances = false))
        // Even a computed two-chain result stays hidden while
        // balances are hidden (the render rule checks the flag
        // itself, not only the suppressed computation).
        assertFalse(ChainAllocationPolicy.stripVisible(result, hideBalances = true))
    }

    @Test
    fun dominantChainIsTheLargestAndTiesBreakByChainId() {
        val result = ChainAllocationPolicy.compute(
            listOf(
                holding(8453L, "Base", "100"),
                holding(-1L, "Bitcoin", "100"),
                holding(1L, "Ethereum", "50"),
            ),
            hideBalances = false,
        )
        assertEquals(-1L, result.dominantChainId)
    }
}
