package com.bawa.wallet.market

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/**
 * DS-6 (mapping S8): the scrub tooltip's placement. Under
 * test: the scale replication (the renderers' own padded
 * scales over the recorded points — a flat series gets its
 * visible band, a real series its 8% pad; the candle scale
 * spans the traded extremes and reserves the volume band),
 * the vertical anchor (a value's fraction from the top), and
 * the bubble placement (above the point, below when the
 * point rides the top, clamped inside the plot, and the
 * shipped top placement for a point-less gap pick).
 */
class ChartTooltipPolicyTest {

    private fun candle(low: String, high: String, close: String, volume: String?) = Candle(
        epochSeconds = 0L,
        open = BigDecimal(close),
        high = BigDecimal(high),
        low = BigDecimal(low),
        close = BigDecimal(close),
        volume = volume?.let { BigDecimal(it) },
    )

    @Test
    fun lineScalePadsARealSeriesByEightPercent() {
        val (min, max) = ChartTooltipPolicy.lineScale(
            listOf(BigDecimal("100"), BigDecimal("110")),
        )!!
        assertEquals(99.2f, min, 0.01f)
        assertEquals(110.8f, max, 0.01f)
    }

    @Test
    fun lineScaleGivesAFlatSeriesItsVisibleBand() {
        val (min, max) = ChartTooltipPolicy.lineScale(
            listOf(BigDecimal("100"), BigDecimal("100")),
        )!!
        assertEquals(99.9f, min, 0.001f)
        assertEquals(100.1f, max, 0.001f)
    }

    @Test
    fun lineScaleNeedsTwoPoints() {
        assertNull(ChartTooltipPolicy.lineScale(listOf(BigDecimal("100"))))
        assertNull(ChartTooltipPolicy.lineScale(emptyList()))
    }

    @Test
    fun candleScaleSpansTheTradedExtremesAndReservesTheVolumeBand() {
        val (min, max, area) = ChartTooltipPolicy.candleScale(
            listOf(
                candle("90", "120", "110", "5"),
                candle("95", "115", "100", "7"),
            ),
        )!!
        assertEquals(87.6f, min, 0.01f)
        assertEquals(122.4f, max, 0.01f)
        assertEquals(0.8f, area, 0.0001f)
    }

    @Test
    fun candleScaleWithoutVolumeUsesTheFullHeight() {
        val (_, _, area) = ChartTooltipPolicy.candleScale(
            listOf(
                candle("90", "120", "110", null),
                candle("95", "115", "100", null),
            ),
        )!!
        assertEquals(1f, area, 0.0001f)
    }

    @Test
    fun candleScaleNeedsTwoCandles() {
        assertNull(ChartTooltipPolicy.candleScale(listOf(candle("90", "120", "110", "5"))))
    }

    @Test
    fun yFractionRunsFromTheTop() {
        assertEquals(0f, ChartTooltipPolicy.yFraction(110.8f, 99.2f, 110.8f), 0.0001f)
        assertEquals(1f, ChartTooltipPolicy.yFraction(99.2f, 99.2f, 110.8f), 0.0001f)
        assertEquals(0.5f, ChartTooltipPolicy.yFraction(105f, 99.2f, 110.8f), 0.001f)
    }

    @Test
    fun yFractionClampsOutsideTheScale() {
        assertEquals(0f, ChartTooltipPolicy.yFraction(200f, 99.2f, 110.8f), 0.0001f)
        assertEquals(1f, ChartTooltipPolicy.yFraction(50f, 99.2f, 110.8f), 0.0001f)
    }

    @Test
    fun bubbleRestsAboveALowPoint() {
        // Point at 80% of a 600 px plot: 480 − gap 24 − bubble 60.
        assertEquals(
            396,
            ChartTooltipPolicy.bubbleTopPx(0.8f, plotHeightPx = 600, bubbleHeightPx = 60),
        )
    }

    @Test
    fun bubbleDropsBelowAHighPoint() {
        // Point at 5%: above would leave the plot, so below: 30 + gap 24.
        assertEquals(
            54,
            ChartTooltipPolicy.bubbleTopPx(0.05f, plotHeightPx = 600, bubbleHeightPx = 60),
        )
    }

    @Test
    fun bubbleClampsInsideAShortPlot() {
        // Below-placement would end past the plot's bottom:
        // clamped to plotHeight − bubbleHeight.
        assertEquals(
            40,
            ChartTooltipPolicy.bubbleTopPx(0.5f, plotHeightPx = 100, bubbleHeightPx = 60),
        )
    }

    @Test
    fun bubbleKeepsTheTopPlacementWithoutAPoint() {
        assertEquals(
            0,
            ChartTooltipPolicy.bubbleTopPx(null, plotHeightPx = 600, bubbleHeightPx = 60),
        )
    }

    @Test
    fun bubbleKeepsTheTopPlacementBeforeMeasurement() {
        assertEquals(
            0,
            ChartTooltipPolicy.bubbleTopPx(0.5f, plotHeightPx = 0, bubbleHeightPx = 0),
        )
    }
}
