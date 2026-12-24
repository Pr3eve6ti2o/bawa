package com.bawa.wallet.market

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/**
 * SIMP (token-detail enrichment): the chart series' own
 * extremes. The honesty rules under test: candles (true
 * traded high/low) win over closes when the page holds
 * them, the line series falls back to its closes, and
 * fewer than two points is not a range — null, so the
 * section omits the rows instead of printing one price
 * twice.
 */
class RangeStatsPolicyTest {

    private fun point(close: String, ts: Long) =
        ChartPoint(ts, BigDecimal(close))

    private fun candle(high: String, low: String, close: String, ts: Long) =
        Candle(ts, BigDecimal(close), BigDecimal(high), BigDecimal(low), BigDecimal(close), null)

    @Test
    fun candlesWinOverCloses() {
        // The candle extremes exceed every close — the
        // traded range is wider than the close series, and
        // the policy must report the traded one.
        val points = listOf(point("10", 1), point("12", 2), point("11", 3))
        val candles = listOf(
            candle("15", "9", "10", 1),
            candle("14", "8", "11", 2),
        )
        val extremes = RangeStatsPolicy.extremes(points, candles)!!
        assertEquals(0, BigDecimal("15").compareTo(extremes.high))
        assertEquals(0, BigDecimal("8").compareTo(extremes.low))
    }

    @Test
    fun lineSeriesFallsBackToItsCloses() {
        val points = listOf(point("10", 1), point("12.5", 2), point("11", 3))
        val extremes = RangeStatsPolicy.extremes(points, emptyList())!!
        assertEquals(0, BigDecimal("12.5").compareTo(extremes.high))
        assertEquals(0, BigDecimal("10").compareTo(extremes.low))
    }

    @Test
    fun aSingleCandleDoesNotMakeARange() {
        // One candle is a point, not a range — but the line
        // series behind it still is one, and is used.
        val points = listOf(point("10", 1), point("12", 2))
        val candles = listOf(candle("99", "1", "10", 1))
        val extremes = RangeStatsPolicy.extremes(points, candles)!!
        assertEquals(0, BigDecimal("12").compareTo(extremes.high))
        assertEquals(0, BigDecimal("10").compareTo(extremes.low))
    }

    @Test
    fun fewerThanTwoPointsIsNoRange() {
        assertNull(RangeStatsPolicy.extremes(emptyList(), emptyList()))
        assertNull(RangeStatsPolicy.extremes(listOf(point("10", 1)), emptyList()))
        assertNull(
            RangeStatsPolicy.extremes(
                emptyList(),
                listOf(candle("11", "9", "10", 1)),
            ),
        )
    }

    @Test
    fun flatSeriesIsAHonestRange() {
        // A pegged series really did trade in a zero-width
        // band of closes — high == low is a fact, not a
        // missing range.
        // BH-507 supersedes: a flat series is omitted, not
        // printed as a zero-width range.
        val points = listOf(point("1.00", 1), point("1.00", 2), point("1.00", 3))
        assertEquals(null, RangeStatsPolicy.extremes(points, emptyList()))
    }

    @Test
    fun rangeLabelsNameTheShippedRanges() {
        assertEquals("24h", RangeStatsPolicy.rangeLabel(ChartRange.H24))
        assertEquals("7d", RangeStatsPolicy.rangeLabel(ChartRange.D7))
        assertEquals("30d", RangeStatsPolicy.rangeLabel(ChartRange.D30))
    }
}
