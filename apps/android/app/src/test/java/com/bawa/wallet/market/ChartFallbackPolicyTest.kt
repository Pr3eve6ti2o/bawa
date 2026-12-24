package com.bawa.wallet.market

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * QA2-003: the token page's degraded chart — the series the
 * page falls back to when the OHLCV leg produced nothing
 * plottable but the stats leg did. Every point must be a
 * figure the stats payload itself states, anchored to the
 * page's own price; anything less complete voids the
 * fallback whole.
 */
class ChartFallbackPolicyTest {

    private val now = 1_800_000_000L

    private fun stats(
        price: String = "100",
        h24: String? = "-50",
        h6: String? = "-20",
        h1: String? = "-10",
    ) = PairStats(
        pairAddress = "0xpair",
        chartPairAddress = "0xpair",
        dexId = "uniswap",
        priceUsd = BigDecimal(price),
        changeH24 = h24?.let { BigDecimal(it) },
        changeH6 = h6?.let { BigDecimal(it) },
        changeH1 = h1?.let { BigDecimal(it) },
        volumeH24 = null,
        liquidityUsd = null,
        marketCap = null,
        fdv = null,
    )

    @Test
    fun fallbackReconstructsWindowStartsFromTheStatsPrice() {
        val points = ChartFallbackPolicy.fallbackPoints(stats(), ChartRange.H24, now)
        assertEquals(4, points.size)
        // Price 100 after a −50% day means the day STARTED at
        // 200 — the inversion is the payload's own arithmetic.
        assertEquals(0, BigDecimal("200").compareTo(points[0].close))
        assertEquals(now - 86_400L, points[0].epochSeconds)
        assertEquals(0, BigDecimal("125").compareTo(points[1].close))
        assertEquals(now - 21_600L, points[1].epochSeconds)
        assertTrue(points[2].close > BigDecimal("111") && points[2].close < BigDecimal("112"))
        assertEquals(now - 3_600L, points[2].epochSeconds)
        // The last point IS the page price, at now.
        assertEquals(0, BigDecimal("100").compareTo(points[3].close))
        assertEquals(now, points[3].epochSeconds)
        // Ascending in time — the chart's scrub policy reads
        // recorded buckets in order.
        assertEquals(points.map { it.epochSeconds }.sorted(), points.map { it.epochSeconds })
    }

    @Test
    fun fallbackNeedsEveryWindow() {
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(h24 = null), ChartRange.H24, now).isEmpty())
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(h6 = null), ChartRange.H24, now).isEmpty())
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(h1 = null), ChartRange.H24, now).isEmpty())
    }

    @Test
    fun fallbackIsH24Only() {
        // A 24h checkpoint series must never wear a 7D/30D
        // axis — those ranges keep the honest unavailable
        // state instead.
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(), ChartRange.D7, now).isEmpty())
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(), ChartRange.D30, now).isEmpty())
    }

    @Test
    fun fallbackVoidsOnImpossibleInputs() {
        // A recorded fall of 100%+ makes the window's start
        // price undefined (division by a non-positive factor).
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(h24 = "-100"), ChartRange.H24, now).isEmpty())
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(h1 = "-150"), ChartRange.H24, now).isEmpty())
        // No price, no anchor.
        assertTrue(ChartFallbackPolicy.fallbackPoints(stats(price = "0"), ChartRange.H24, now).isEmpty())
    }

    @Test
    fun fallbackRisesAndFallsWithTheWindows() {
        // A +100% day halves back to the start price; the
        // checkpoints in between follow their own windows.
        val points = ChartFallbackPolicy.fallbackPoints(
            stats(price = "80", h24 = "100", h6 = "0", h1 = "0"),
            ChartRange.H24, now,
        )
        assertEquals(0, BigDecimal("40").compareTo(points[0].close))
        assertEquals(0, BigDecimal("80").compareTo(points[1].close))
        assertEquals(0, BigDecimal("80").compareTo(points[3].close))
    }
}
