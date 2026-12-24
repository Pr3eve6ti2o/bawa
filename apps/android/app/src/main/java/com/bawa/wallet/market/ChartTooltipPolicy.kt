package com.bawa.wallet.market

import java.math.BigDecimal
import kotlin.math.roundToInt

/**
 * DS-6 (mapping S8): the scrub tooltip's placement — the
 * Aceternity Tooltip Card translation. The MK-2 bubble already
 * followed the scrub point horizontally along the plot's top;
 * DS-6 anchors it to the point itself: the bubble sits beside
 * the selected point (above it, or below when the point rides
 * too close to the top), clamped inside the plot, so the
 * readout travels with the finger instead of living at a
 * fixed edge.
 *
 * The vertical anchor needs the point's position on the
 * chart's own scale. This policy replicates the renderers'
 * scale arithmetic exactly — [com.bawa.wallet.ui.screens.PriceChart]'s
 * padded close scale for the line, and
 * [com.bawa.wallet.ui.screens.CandleChart]'s traded-extremes
 * scale plus its volume-band share for candles — over the
 * chart's own recorded points. It invents nothing: no
 * interpolation, no new data; a gap pick has no point and
 * keeps the bubble at the plot's top, as shipped.
 *
 * Pure geometry: fractions and pixel offsets only, so the
 * whole placement is JVM-pinned.
 */
object ChartTooltipPolicy {

    /** Vertical breathing room between the point and the bubble, in px (8 dp at 3×). */
    const val GAP_PX = 24

    /**
     * The line chart's padded scale over the closes, replicating
     * PriceChart: a flat series gets its visible band (0.1% of
     * the level, 0.01 at zero), a real series an 8% pad on both
     * sides. Null below two points (the chart renders nothing).
     */
    fun lineScale(closes: List<BigDecimal>): Pair<Float, Float>? {
        if (closes.size < 2) return null
        val values = closes.map { it.toFloat() }
        var min = values.min()
        var max = values.max()
        if (max - min < 1e-9f) {
            val pad = if (min == 0f) 0.01f else min * 0.001f
            min -= pad
            max += pad
        } else {
            val pad = (max - min) * 0.08f
            min -= pad
            max += pad
        }
        return min to max
    }

    /**
     * The candle chart's scale: the traded extremes (lowest low
     * to highest high — the renderer's own range), the same
     * padding discipline, and the price area's share of the
     * plot height (the bottom 20% is the volume band when any
     * candle carries a positive volume; otherwise the price
     * uses the full height). Returns (min, max, priceAreaFraction).
     */
    fun candleScale(candles: List<Candle>): Triple<Float, Float, Float>? {
        if (candles.size < 2) return null
        var min = candles.minOf { it.low }.toFloat()
        var max = candles.maxOf { it.high }.toFloat()
        if (max - min < 1e-9f) {
            val pad = if (min == 0f) 0.01f else min * 0.001f
            min -= pad
            max += pad
        } else {
            val pad = (max - min) * 0.08f
            min -= pad
            max += pad
        }
        val hasVolume = candles.any { (it.volume?.signum() ?: 0) > 0 }
        return Triple(min, max, if (hasVolume) 0.8f else 1f)
    }

    /** A value's distance from the plot's top edge, as a 0..1 fraction of the scaled area. */
    fun yFraction(value: Float, min: Float, max: Float): Float {
        if (max - min < 1e-9f) return 0.5f
        return (1f - (value - min) / (max - min)).coerceIn(0f, 1f)
    }

    /**
     * The bubble's top edge, in px from the plot's top.
     * [anchorYFraction] is the selected point's position as a
     * fraction of the FULL plot height; null (a gap pick, or no
     * measurable point) keeps the shipped top placement, 0.
     * Otherwise the bubble rests above the point with [GAP_PX]
     * of room; when that would leave the plot it goes below
     * the point instead; the result is always clamped so the
     * bubble stays fully inside the plot.
     */
    fun bubbleTopPx(
        anchorYFraction: Float?,
        plotHeightPx: Int,
        bubbleHeightPx: Int,
        gapPx: Int = GAP_PX,
    ): Int {
        if (anchorYFraction == null || plotHeightPx <= 0 || bubbleHeightPx <= 0) return 0
        val pointY = (anchorYFraction * plotHeightPx).roundToInt()
        val above = pointY - gapPx - bubbleHeightPx
        val top = if (above >= 0) above else pointY + gapPx
        return top.coerceIn(0, maxOf(0, plotHeightPx - bubbleHeightPx))
    }
}
