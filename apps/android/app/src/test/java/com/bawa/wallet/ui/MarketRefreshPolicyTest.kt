package com.bawa.wallet.ui

import com.bawa.wallet.market.Candle
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.market.ChartRange
import com.bawa.wallet.market.PairStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * UI2-8: the token page's refresh discipline. The honesty
 * rules under test: one loader serves entry, range switches,
 * Retry and pull-to-refresh; a reload of the page on screen
 * never blanks the data it set out to update — not while it
 * runs, and not when it lands nothing new; a first load and
 * a range switch keep the blank loading publish they have
 * always had.
 */
class MarketRefreshPolicyTest {

    private val key = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"

    private val stats = PairStats(
        pairAddress = "0x0000000000000000000000000000000000000000",
        chartPairAddress = "0x0000000000000000000000000000000000000000",
        dexId = "uniswap",
        priceUsd = BigDecimal("1.00"),
        changeH24 = BigDecimal("0.50"),
        changeH6 = null, changeH1 = null,
        volumeH24 = BigDecimal("45600000"),
        liquidityUsd = BigDecimal("5000000"),
        marketCap = null, fdv = null,
        pairBaseSymbol = "USDC",
        pairQuoteSymbol = "WETH",
        tradesH24 = 21376,
        pairCreatedAtMillis = 1_700_000_000_000L,
    )

    private val points = (0 until 24).map { i ->
        ChartPoint(1_764_000_000L + i * 3600L, BigDecimal("1.00"))
    }

    private val candles = (0 until 24).map { i ->
        Candle(
            1_764_000_000L + i * 3600L,
            BigDecimal("1.00"), BigDecimal("1.01"),
            BigDecimal("0.99"), BigDecimal("1.00"), null,
        )
    }

    /** A landed page: stats + chart, fetched at [at]. */
    private fun landed(at: Long, range: ChartRange = ChartRange.H24) = AssetMarketUi(
        assetKey = key,
        stats = stats,
        points = points,
        range = range,
        loading = false,
        candles = candles,
        statsOutcome = StatsOutcome.OK,
        statsAtMillis = at,
        chartAtMillis = at,
        chartFailed = false,
    )

    // ---- samePage / hasData ----------------------------------

    @Test
    fun samePageMatchesKeyAndRangeOnly() {
        val prior = landed(at = 1_000L)
        assertTrue(MarketRefreshPolicy.samePage(prior, key, ChartRange.H24))
        assertFalse(MarketRefreshPolicy.samePage(prior, key, ChartRange.D7))
        assertFalse(MarketRefreshPolicy.samePage(prior, "1:native", ChartRange.H24))
        assertFalse(MarketRefreshPolicy.samePage(null, key, ChartRange.H24))
    }

    @Test
    fun hasDataNeedsAPriceOrAChart() {
        assertTrue(MarketRefreshPolicy.hasData(landed(at = 1_000L)))
        assertTrue(
            MarketRefreshPolicy.hasData(
                landed(at = 1_000L).copy(stats = null),
            ),
        )
        assertTrue(
            MarketRefreshPolicy.hasData(
                landed(at = 1_000L).copy(points = emptyList(), candles = emptyList()),
            ),
        )
        assertFalse(
            MarketRefreshPolicy.hasData(
                landed(at = 1_000L).copy(
                    stats = null, points = emptyList(), candles = emptyList(),
                ),
            ),
        )
    }

    // ---- loadingState -----------------------------------------

    @Test
    fun loadingStateFirstLoadIsTheBlankLoadingPublish() {
        val state = MarketRefreshPolicy.loadingState(null, key, ChartRange.H24)
        assertEquals(key, state.assetKey)
        assertEquals(ChartRange.H24, state.range)
        assertTrue(state.loading)
        assertNull(state.stats)
        assertTrue(state.points.isEmpty())
        assertEquals(StatsOutcome.LOADING, state.statsOutcome)
    }

    @Test
    fun loadingStateRangeSwitchIsTheBlankLoadingPublish() {
        // The prior page holds data, but for another range:
        // its chart is not the new range's last-good data.
        val state = MarketRefreshPolicy.loadingState(
            landed(at = 1_000L, range = ChartRange.H24), key, ChartRange.D7,
        )
        assertTrue(state.loading)
        assertNull(state.stats)
        assertTrue(state.points.isEmpty())
        assertEquals(StatsOutcome.LOADING, state.statsOutcome)
    }

    @Test
    fun loadingStateOtherAssetIsTheBlankLoadingPublish() {
        val state = MarketRefreshPolicy.loadingState(
            landed(at = 1_000L), "1:native", ChartRange.H24,
        )
        assertNull(state.stats)
        assertEquals(StatsOutcome.LOADING, state.statsOutcome)
    }

    @Test
    fun loadingStateReloadKeepsTheSnapshotOnScreen() {
        val prior = landed(at = 1_000L)
        val state = MarketRefreshPolicy.loadingState(prior, key, ChartRange.H24)
        assertTrue(state.loading)
        assertSame(prior.stats, state.stats)
        assertEquals(prior.points, state.points)
        assertEquals(prior.candles, state.candles)
        assertEquals(1_000L, state.statsAtMillis)
        assertEquals(1_000L, state.chartAtMillis)
        assertEquals(StatsOutcome.OK, state.statsOutcome)
    }

    @Test
    fun loadingStateReloadOfADatalessPageIsTheBlankLoadingPublish() {
        // The bare stats-failed state holds nothing to keep:
        // its retry runs through the skeleton states, exactly
        // as a first load does.
        val failed = AssetMarketUi(
            assetKey = key, stats = null, points = emptyList(),
            range = ChartRange.H24, loading = false,
            statsOutcome = StatsOutcome.FAILED,
        )
        val state = MarketRefreshPolicy.loadingState(failed, key, ChartRange.H24)
        assertTrue(state.loading)
        assertNull(state.stats)
        assertEquals(StatsOutcome.LOADING, state.statsOutcome)
    }

    // ---- failedRefreshState -----------------------------------

    @Test
    fun failedRefreshKeepsTheSnapshotAndMarksItFailed() {
        val prior = landed(at = 1_000L)
        val state = MarketRefreshPolicy.failedRefreshState(
            prior = prior,
            points = emptyList(),
            candles = emptyList(),
            chartLanded = false,
            chartAttemptFailed = true,
            fetchedAtMillis = 2_000L,
        )
        assertFalse(state.loading)
        assertSame(prior.stats, state.stats)
        // The stats fetch time is the DATA's time, not the
        // failed attempt's — the badge ages the data honestly.
        assertEquals(1_000L, state.statsAtMillis)
        assertEquals(StatsOutcome.FAILED, state.statsOutcome)
        // The chart leg failed too: prior chart, prior time,
        // failure marked.
        assertEquals(prior.points, state.points)
        assertEquals(prior.candles, state.candles)
        assertEquals(1_000L, state.chartAtMillis)
        assertTrue(state.chartFailed)
    }

    @Test
    fun failedRefreshWithALandedChartReplacesOnlyTheChart() {
        val prior = landed(at = 1_000L)
        val newPoints = listOf(ChartPoint(1_765_000_000L, BigDecimal("1.01")))
        val newCandles = listOf(
            Candle(
                1_765_000_000L, BigDecimal("1.00"), BigDecimal("1.02"),
                BigDecimal("0.99"), BigDecimal("1.01"), null,
            ),
        )
        val state = MarketRefreshPolicy.failedRefreshState(
            prior = prior,
            points = newPoints,
            candles = newCandles,
            chartLanded = true,
            chartAttemptFailed = false,
            fetchedAtMillis = 2_000L,
        )
        assertSame(prior.stats, state.stats)
        assertEquals(1_000L, state.statsAtMillis)
        assertEquals(StatsOutcome.FAILED, state.statsOutcome)
        assertEquals(newPoints, state.points)
        assertEquals(newCandles, state.candles)
        assertEquals(2_000L, state.chartAtMillis)
        assertFalse(state.chartFailed)
    }

    @Test
    fun failedRefreshWithNoChartAttemptLeavesTheChartExactlyAsItWas() {
        // The kept snapshot's pool is gone from it (stats
        // carry no chart pair): nothing was attempted, so the
        // prior chart state — including an earlier failure
        // mark — stands untouched.
        val prior = landed(at = 1_000L).copy(chartFailed = true)
        val state = MarketRefreshPolicy.failedRefreshState(
            prior = prior,
            points = emptyList(),
            candles = emptyList(),
            chartLanded = false,
            chartAttemptFailed = false,
            fetchedAtMillis = 2_000L,
        )
        assertEquals(prior.points, state.points)
        assertEquals(prior.candles, state.candles)
        assertEquals(1_000L, state.chartAtMillis)
        assertTrue(state.chartFailed)
    }
}
