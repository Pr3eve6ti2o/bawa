package com.bawa.wallet.market

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.ZoneId

/**
 * G10: the scrub policy — selections snap to RECORDED buckets
 * only; a touch in a hole is a gap, never the nearest point in
 * disguise. Fixtures use the app's real bucket steps.
 */
class ChartScrubPolicyTest {

    private val t0 = 1_764_000_000L // a fixed bucket-aligned epoch
    private val utc: ZoneId = ZoneId.of("UTC")

    private fun linePoints(vararg offsetsHours: Long): List<ChartPoint> =
        offsetsHours.map { ChartPoint(t0 + it * 3600L, BigDecimal("100")) }

    private fun candle(ts: Long, close: String = "100") = Candle(
        epochSeconds = ts,
        open = BigDecimal("99"), high = BigDecimal("101"),
        low = BigDecimal("98"), close = BigDecimal(close),
        volume = BigDecimal("1000"),
    )

    @Test
    fun bucketStepsMatchTheFetchGranularities() {
        assertEquals(900L, ChartScrubPolicy.bucketStepSeconds(ChartRange.H24))
        assertEquals(14400L, ChartScrubPolicy.bucketStepSeconds(ChartRange.D7))
        assertEquals(86400L, ChartScrubPolicy.bucketStepSeconds(ChartRange.D30))
    }

    @Test
    fun spanRunsFirstBucketStartToLastBucketEnd() {
        val points = linePoints(0, 1, 2)
        // Mega token-chart: line span is first->last point
        // (the +1 bucket span halved a 2-point young chart).
        assertEquals(2 * 3600L, ChartScrubPolicy.lineSpanSeconds(points, ChartRange.H24))
        assertEquals(0L, ChartScrubPolicy.lineSpanSeconds(points.take(1), ChartRange.H24))
    }

    @Test
    fun timeAtFractionClampsAndScales() {
        assertEquals(t0, ChartScrubPolicy.timeAtFraction(t0, 7200L, -0.5f))
        assertEquals(t0 + 3600L, ChartScrubPolicy.timeAtFraction(t0, 7200L, 0.5f))
        assertEquals(t0 + 7200L, ChartScrubPolicy.timeAtFraction(t0, 7200L, 1.5f))
    }

    @Test
    fun pickLineSnapsToTheNearestRecordedPoint() {
        val points = linePoints(0, 1, 2, 3)
        val pick = ChartScrubPolicy.pickLine(points, ChartRange.H24, t0 + 2 * 3600L + 600L)
        assertEquals(ChartScrubPolicy.LinePick.Selected(2), pick)
    }

    @Test
    fun pickLineCallsAHoleAGap() {
        // Points at hours 0..3 and 10..13: the hole spans 4..9.
        val points = linePoints(0, 1, 2, 3, 10, 11, 12, 13)
        val pick = ChartScrubPolicy.pickLine(points, ChartRange.H24, t0 + 6 * 3600L + 1800L)
        assertTrue(pick is ChartScrubPolicy.LinePick.Gap)
        assertEquals(t0 + 6 * 3600L + 1800L, (pick as ChartScrubPolicy.LinePick.Gap).atSeconds)
    }

    @Test
    fun pickLineAtTheGapEdgeStillSelects() {
        // 1.4 steps from hour 3 is inside the 1.5-step threshold.
        val points = linePoints(0, 1, 2, 3, 10)
        val pick = ChartScrubPolicy.pickLine(
            points, ChartRange.H24, t0 + 3 * 3600L + (900L * 1.4).toLong(),
        )
        assertEquals(ChartScrubPolicy.LinePick.Selected(3), pick)
    }

    @Test
    fun pickCandleSelectsTheContainingBucket() {
        val candles = listOf(candle(t0), candle(t0 + 3600L), candle(t0 + 7200L))
        val pick = ChartScrubPolicy.pickCandle(candles, ChartRange.H24, t0 + 3600L + 450L)
        assertEquals(ChartScrubPolicy.CandlePick.Selected(1, forming = false), pick)
    }

    @Test
    fun pickCandleMarksTheLastBucketForming() {
        val candles = listOf(candle(t0), candle(t0 + 3600L))
        val pick = ChartScrubPolicy.pickCandle(candles, ChartRange.H24, t0 + 3600L + 60L)
        assertEquals(ChartScrubPolicy.CandlePick.Selected(1, forming = true), pick)
    }

    @Test
    fun pickCandleCallsAHoleAndTheTailGaps() {
        val candles = listOf(candle(t0), candle(t0 + 5 * 3600L))
        assertTrue(
            ChartScrubPolicy.pickCandle(candles, ChartRange.H24, t0 + 2 * 3600L)
                is ChartScrubPolicy.CandlePick.Gap,
        )
        // Past the last bucket's end is outside the series.
        assertTrue(
            ChartScrubPolicy.pickCandle(candles, ChartRange.H24, t0 + 6 * 3600L + 1L)
                is ChartScrubPolicy.CandlePick.Gap,
        )
    }

    @Test
    fun returnVsFirstIsExactAndRefusesAZeroBase() {
        assertEquals(
            0, BigDecimal("2.5000").compareTo(
                ChartScrubPolicy.returnVsFirst(BigDecimal("200"), BigDecimal("205")),
            ),
        )
        assertNull(ChartScrubPolicy.returnVsFirst(BigDecimal.ZERO, BigDecimal("5")))
    }

    @Test
    fun formatReturnSignsAndRounds() {
        assertEquals("+2.50%", ChartScrubPolicy.formatReturn(BigDecimal("2.5")))
        assertEquals("-1.20%", ChartScrubPolicy.formatReturn(BigDecimal("-1.2")))
        assertEquals("+0.00%", ChartScrubPolicy.formatReturn(BigDecimal("0.001")))
        assertNull(ChartScrubPolicy.formatReturn(null))
    }

    @Test
    fun tickGateEnforcesSixtyMillis() {
        assertFalse(ChartScrubPolicy.shouldTick(1000L, 1059L))
        assertTrue(ChartScrubPolicy.shouldTick(1000L, 1060L))
    }

    @Test
    fun bucketLabelsCarryTheRange() {
        // t0 = Mon 24 Nov 2025 16:00 UTC (verified against date(1)).
        assertEquals(
            "Mon 24 Nov · 16:00–16:15",
            ChartScrubPolicy.formatBucket(t0, ChartRange.H24, utc),
        )
        assertEquals("Mon 24 Nov", ChartScrubPolicy.formatBucket(t0, ChartRange.D30, utc))
        assertEquals(
            "Mon 24 Nov · 16:00",
            ChartScrubPolicy.formatTimestamp(t0, utc),
        )
    }
}
