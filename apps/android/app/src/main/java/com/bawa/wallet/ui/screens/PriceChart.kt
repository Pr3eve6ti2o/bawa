package com.bawa.wallet.ui.screens

import com.bawa.wallet.ui.theme.SizeTokens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.bawa.wallet.market.Candle
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.ui.theme.priceGainColor
import com.bawa.wallet.ui.theme.priceLossColor
import java.math.BigDecimal

/**
 * Price chart (B20): line + soft area fill drawn on a Canvas — no
 * chart library, matching the design system. Colour follows the
 * series direction (first → last), the convention every top wallet
 * uses. Fewer than two points renders nothing (the caller shows a
 * "no chart data" line instead).
 *
 * U9: two optional parameters, both defaulted so the token page's
 * rendering is unchanged — [height] lets the home portfolio chart
 * draw its subordinate 72 dp variant, and [timeWeighted] spaces
 * points by their real timestamps instead of by index. Index
 * spacing is right for the token page's uniform OHLCV intervals;
 * the home chart's snapshots arrive at irregular intervals, and
 * index spacing would stretch a busy hour across the same width
 * as a quiet day — time-weighting keeps the x-axis honest.
 *
 * VR-3: [lineColor] overrides the direction colour for the
 * line, its gradient fill and the end/selected dots. The token
 * page passes its asset's accent (visual redesign spec section
 * 3.3 — the chart identifies the asset; the change pill beside
 * it keeps reporting direction). Defaulted null: every other
 * caller (the home chart above all) keeps the direction colour
 * byte-for-byte.
 */
@Composable
fun PriceChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = SizeTokens.ChartHeight,
    timeWeighted: Boolean = false,
    // G10: token-page scrub variant — the axis is the series'
    // own bucket span ([spanSeconds], from ChartScrubPolicy),
    // the line BREAKS across holes larger than 1.5 bucket steps
    // instead of bridging them (a bridge would draw a price
    // path the source never reported), and a selected recorded
    // point gets the crosshair + dot in [markerColor].
    gapAware: Boolean = false,
    bucketStepSeconds: Long = 0L,
    spanSeconds: Long = 0L,
    selectedIndex: Int? = null,
    markerColor: Color = com.bawa.wallet.ui.theme.SemanticColors.Muted,
    lineColor: Color? = null,
) {
    if (points.size < 2) return
    // Golden+ chart clamp (batch H): the full-size chart
    // is 24% of viewport height within [168, 200]; explicit
    // subordinate heights (home 72dp) pass through.
    val viewportDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat()
    val drawHeight = if (height >= SizeTokens.ChartHeight) {
        SizeTokens.chartHeightFor(viewportDp)
    } else {
        height
    }
    val up = points.last().close >= points.first().close
    // B13-03: down is the price-loss role, never scheme
    // error (G6 split) — error is pale pink in dark/night
    // and read as a second, washed-out red beside the
    // ChangePill's loss colour on the same page.
    val resolvedLineColor = lineColor ?: if (up) priceGainColor() else priceLossColor()
    Canvas(modifier = modifier.fillMaxWidth().height(drawHeight)) {
        // RETEST10H SA-25: normalise by the largest close in
        // BigDecimal before Float — extreme memecoin prices
        // (1e-40 / 1e40) under/overflow Float raw.
        val scaleRef = points.maxOf { it.close.abs() }
        val values = if (scaleRef.signum() == 0) {
            points.map { 0f }
        } else {
            points.map {
                it.close.divide(scaleRef, 12, java.math.RoundingMode.HALF_UP).toFloat()
            }
        }
        var min = values.min()
        var max = values.max()
        // DEEPTEST D: flatness is RELATIVE — an absolute 1e-9
        // band called every sub-1e-9 memecoin series flat and
        // padded it into a clipped non-chart.
        if (max - min <= kotlin.math.max(kotlin.math.abs(max), kotlin.math.abs(min)) * 1e-6f) {
            // A flat series (stablecoin at peg): give it a visible band.
            val pad = if (min == 0f) 0.01f else kotlin.math.abs(min) * 0.001f
            min -= pad
            max += pad
        } else {
            val pad = (max - min) * 0.08f
            min -= pad
            max += pad
        }
        val inset = SizeTokens.ChartMarkerRadius.toPx()
        val plotWidth = (size.width - inset * 2).coerceAtLeast(1f)
        val stepX = plotWidth / (values.size - 1)
        // U9: time-weighted spacing when asked for and the series
        // has a real time span; otherwise index spacing, exactly
        // as the token page has always drawn.
        val tsSpan = points.last().epochSeconds - points.first().epochSeconds
        fun x(i: Int) = if (timeWeighted && tsSpan > 0) {
            (points[i].epochSeconds - points.first().epochSeconds).toFloat() /
                tsSpan.toFloat() * plotWidth + inset
        } else {
            inset + i * stepX
        }
        fun y(v: Float) = size.height - (v - min) / (max - min) * size.height

        if (gapAware && spanSeconds > 0L && bucketStepSeconds > 0L) {
            // G10: time-x with honest gaps. Segments split where
            // consecutive buckets are more than 1.5 steps apart;
            // each segment gets its own line + gradient fill.
            // Wave13: vertical marker inset — y() spans the
            // full height, so the end/selected dot (radius
            // ChartMarkerRadius/Halo) clipped flat against
            // the plot's top/bottom edge at the extreme
            // point. Gap/token path only; the plain home
            // path below stays byte-identical (homepage
            // intact).
            val yInset = SizeTokens.ChartHaloRadius.toPx()
            fun gy(v: Float) = yInset +
                (size.height - yInset * 2) -
                (v - min) / (max - min) * (size.height - yInset * 2)
            val firstTs = points.first().epochSeconds
            fun gx(i: Int) =
                (points[i].epochSeconds - firstTs).toFloat() / spanSeconds.toFloat() * plotWidth + inset
            val gapThreshold = bucketStepSeconds * com.bawa.wallet.market.ChartScrubPolicy.GAP_FACTOR
            fun drawSegment(from: Int, toExclusive: Int) {
                if (toExclusive - from < 1) return
                val segLine = Path()
                for (i in from until toExclusive) {
                    if (i == from) segLine.moveTo(gx(i), gy(values[i])) else segLine.lineTo(gx(i), gy(values[i]))
                }
                val segArea = Path()
                segArea.addPath(segLine)
                segArea.lineTo(gx(toExclusive - 1), size.height)
                segArea.lineTo(gx(from), size.height)
                segArea.close()
                drawPath(
                    path = segArea,
                    brush = Brush.verticalGradient(
                        colors = listOf(resolvedLineColor.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.ChartFill), resolvedLineColor.copy(alpha = 0f)),
                    ),
                )
                drawPath(path = segLine, color = resolvedLineColor, style = Stroke(width = SizeTokens.ChartLineStroke.toPx(), cap = StrokeCap.Round))
                // Step 3: sparse series marks every recorded
                // point — the straight joins stay honest
                // (no smoothing inventing prices), the dots
                // show where data actually exists.
                if (toExclusive - from <= 12) {
                    for (i in from until toExclusive) {
                        drawCircle(
                            color = resolvedLineColor,
                            radius = SizeTokens.ChartPointRadius.toPx(),
                            center = Offset(gx(i), gy(values[i])),
                        )
                    }
                }
            }
            val bridgeGaps = com.bawa.wallet.market.ChartScrubPolicy
                .bridgeGapIndices(points, bucketStepSeconds).toSet()
            var segmentStart = 0
            for (i in 1 until points.size) {
                val gap = points[i].epochSeconds - points[i - 1].epochSeconds
                if (gap.toDouble() > gapThreshold) {
                    drawSegment(segmentStart, i)
                    // RETEST10H VA-16 + mega token-chart: a bare
                    // white gap reads as a broken chart, and the
                    // old <=4-bucket bridge cap left sparse
                    // series (CELO thin-pool dots) floating.
                    // EVERY hole bridges with a DASHED line —
                    // visually connected, honestly marked as no
                    // reported price in between (scrub still
                    // answers "No quote" inside the hole).
                    if (i in bridgeGaps) {
                        drawLine(
                            color = resolvedLineColor.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.ChartBridge),
                            start = Offset(gx(i - 1), gy(values[i - 1])),
                            end = Offset(gx(i), gy(values[i])),
                            strokeWidth = SizeTokens.ChartLineStroke.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = androidx.compose.ui.graphics.PathEffect
                                .dashPathEffect(floatArrayOf(SizeTokens.ChartDash.toPx(), SizeTokens.ChartDash.toPx())),
                        )
                    }
                    segmentStart = i
                }
            }
            drawSegment(segmentStart, points.size)
            // RECHECK F1: singleton segments are recorded
            // quotes — draw each as a dot so a sparse series
            // never renders as an empty plot with one segment.
            com.bawa.wallet.market.ChartScrubPolicy
                .lineSegmentsWithStep(points, bucketStepSeconds)
                .filter { it.first == it.last }
                .forEach { seg ->
                    drawCircle(
                        color = resolvedLineColor,
                        radius = SizeTokens.ChartMarkerRadius.toPx(),
                        center = Offset(gx(seg.first), gy(values[seg.first])),
                    )
                }
            selectedIndex?.takeIf { it in points.indices }?.let { sel ->
                drawLine(
                    color = markerColor,
                    start = Offset(gx(sel), 0f),
                    end = Offset(gx(sel), size.height),
                    strokeWidth = SizeTokens.Hairline.toPx(),
                )
                drawCircle(color = markerColor, radius = SizeTokens.ChartHaloRadius.toPx(), center = Offset(gx(sel), gy(values[sel])))
                drawCircle(color = resolvedLineColor, radius = SizeTokens.ChartLineStroke.toPx(), center = Offset(gx(sel), gy(values[sel])))
            }
            // MK-2 (teardown move 8): the end-point dot the
            // plain path has always drawn — the gap-aware path
            // was missing it. It marks the last RECORDED point,
            // even when that point opens a one-point segment
            // (whose line/fill are degenerate): the price was
            // reported, so its dot is honest.
            drawCircle(
                color = resolvedLineColor,
                radius = SizeTokens.ChartMarkerRadius.toPx(),
                center = Offset(gx(points.lastIndex), y(values.last())),
            )
            return@Canvas
        }

        val line = Path()
        values.forEachIndexed { i, v ->
            if (i == 0) line.moveTo(x(i), y(v)) else line.lineTo(x(i), y(v))
        }
        val area = Path()
        area.addPath(line)
        area.lineTo(size.width, size.height)
        area.lineTo(0f, size.height)
        area.close()
        drawPath(
            path = area,
            brush = Brush.verticalGradient(
                colors = listOf(resolvedLineColor.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.ChartFill), resolvedLineColor.copy(alpha = 0f)),
            ),
        )
        drawPath(path = line, color = resolvedLineColor, style = Stroke(width = SizeTokens.ChartLineStroke.toPx(), cap = StrokeCap.Round))
        drawCircle(
            color = resolvedLineColor,
            radius = SizeTokens.ChartMarkerRadius.toPx(),
            center = Offset(x(values.lastIndex), y(values.last())),
        )
    }
}


// ---------------------------------------------------------------------
// U12: candlestick rendering. Pure derivations first (JVM-tested),
// then the Canvas renderer. The line chart above is untouched — the
// token page offers both, the home chart keeps the line.
// ---------------------------------------------------------------------

/**
 * One candle's drawable shape, derived purely from its OHLC: the
 * body spans open↔close (top = the higher of the two), the wick
 * spans the full high↔low. [up] follows the line chart's direction
 * convention (last vs first there, close vs open here): a candle
 * that closed at or above its open is up — a doji (close == open)
 * is up, never a third colour.
 */
data class CandleShape(
    val up: Boolean,
    val bodyTop: BigDecimal,
    val bodyBottom: BigDecimal,
    val wickTop: BigDecimal,
    val wickBottom: BigDecimal,
)

fun candleShape(candle: Candle): CandleShape = CandleShape(
    up = candle.close >= candle.open,
    bodyTop = maxOf(candle.open, candle.close),
    bodyBottom = minOf(candle.open, candle.close),
    wickTop = candle.high,
    wickBottom = candle.low,
)

/**
 * The window's real traded extremes: lowest low to highest high.
 * These are what the candle chart's min/max labels show — closes
 * would understate the range the candles themselves draw (a wick
 * visibly reaches prices no close label would admit to).
 */
fun candlePriceRange(candles: List<Candle>): Pair<BigDecimal, BigDecimal>? {
    if (candles.isEmpty()) return null
    return candles.minOf { it.low } to candles.maxOf { it.high }
}

/** The window's largest reported volume; null when no candle carries a positive one. */
fun candleMaxVolume(candles: List<Candle>): BigDecimal? =
    candles.mapNotNull { it.volume }.filter { it.signum() > 0 }.maxOrNull()

/** A candle's volume as a 0..1 fraction of the window max; 0 for missing/zero volume. */
fun candleVolumeFraction(candle: Candle, maxVolume: BigDecimal): Float {
    val volume = candle.volume ?: return 0f
    if (maxVolume.signum() <= 0) return 0f
    // Wave13: divide in BigDecimal first — raw toFloat()
    // under/overflows on extreme memecoin volumes, the
    // same defect SA-25 fixed for the line chart.
    return volume.divide(maxVolume, 12, java.math.RoundingMode.HALF_UP)
        .toFloat().coerceIn(0f, 1f)
}

/**
 * Wave13: candle prices normalised by the window's largest
 * extreme in BigDecimal before Float (SA-25 for candles) —
 * a 1e-40 memecoin candle raw-toFloat()s to 0 and a 1e40
 * one to Infinity, drawing a flat/clipped non-chart.
 */
internal fun candleNormalised(value: BigDecimal, scaleRef: BigDecimal): Float =
    if (scaleRef.signum() == 0) 0f else value
        .divide(scaleRef, 12, java.math.RoundingMode.HALF_UP).toFloat()

/**
 * Candlestick chart (U12): bodies + wicks in the app's Success /
 * error tints, volume bars in the bottom 20% of the height (the
 * wave-3 report's proportion), tinted like their candle at low
 * alpha. The price scale spans the candles' real extremes
 * ([candlePriceRange]) with the line chart's padding discipline.
 * When no candle carries volume the band collapses and price uses
 * the full height — no empty band pretending volume exists.
 * Fewer than two candles renders nothing, like [PriceChart].
 */
@Composable
fun CandleChart(
    candles: List<Candle>,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = SizeTokens.ChartHeight,
    // G10: time-weighted variant for scrubbing — bodies sit at
    // their bucket's position on the series' own span instead
    // of evenly spaced slots, so a hole in the series is a hole
    // on the chart; [selectedIndex] gets an outline so the
    // readout's candle is findable on the plot.
    timeWeighted: Boolean = false,
    bucketStepSeconds: Long = 0L,
    spanSeconds: Long = 0L,
    selectedIndex: Int? = null,
    selectedColor: Color = com.bawa.wallet.ui.theme.SemanticColors.Muted,
) {
    if (candles.size < 2) return
    val viewportDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat()
    val drawHeight = if (height >= SizeTokens.ChartHeight) {
        SizeTokens.chartHeightFor(viewportDp)
    } else {
        height
    }
    val range = candlePriceRange(candles) ?: return
    val maxVolume = candleMaxVolume(candles)
    val upColor = priceGainColor() // DL-238: G6 gain role
    val downColor = priceLossColor() // B13-03: G6 loss role, as the line chart
    Canvas(modifier = modifier.fillMaxWidth().height(drawHeight)) {
        val volumeHeight = if (maxVolume != null) size.height * 0.2f else 0f
        val priceHeight = size.height - volumeHeight
        val scaleRef = maxOf(range.first.abs(), range.second.abs())
        fun n(v: BigDecimal) = candleNormalised(v, scaleRef)
        var min = n(range.first)
        var max = n(range.second)
        // DEEPTEST D: relative flatness, as in PriceChart.
        if (max - min <= kotlin.math.max(kotlin.math.abs(max), kotlin.math.abs(min)) * 1e-6f) {
            val pad = if (min == 0f) 0.01f else kotlin.math.abs(min) * 0.001f
            min -= pad
            max += pad
        } else {
            val pad = (max - min) * 0.08f
            min -= pad
            max += pad
        }
        fun y(v: Float) = priceHeight - (v - min) / (max - min) * priceHeight

        val slot = size.width / candles.size
        val bodyWidth = slot * 0.62f
        val wickWidth = SizeTokens.ChartLineStrokeThin.toPx()
        val minBodyPx = SizeTokens.ChartLineStrokeThin.toPx()
        // G10: in time-weighted mode the slot is the bucket's
        // share of the span, and a candle's centre is its
        // bucket's centre on the time axis.
        val timeAxis = timeWeighted && spanSeconds > 0L && bucketStepSeconds > 0L
        val timeSlot = if (timeAxis) size.width * bucketStepSeconds.toFloat() / spanSeconds.toFloat() else slot
        val timeBodyWidth = timeSlot * 0.62f
        val firstTs = candles.first().epochSeconds
        candles.forEachIndexed { i, candle ->
            val shape = candleShape(candle)
            val color = if (shape.up) upColor else downColor
            val cx = if (timeAxis) {
                (candle.epochSeconds - firstTs).toFloat() / spanSeconds.toFloat() * size.width + timeSlot / 2f
            } else {
                slot * i + slot / 2f
            }
            val bw = if (timeAxis) timeBodyWidth else bodyWidth
            // Wick: the full high→low span, centred in the slot.
            drawLine(
                color = color,
                start = Offset(cx, y(n(shape.wickTop))),
                end = Offset(cx, y(n(shape.wickBottom))),
                strokeWidth = wickWidth,
            )
            // Body: open↔close; a doji still gets a visible sliver.
            val bodyTopPx = y(n(shape.bodyTop))
            val bodyBottomPx = maxOf(y(n(shape.bodyBottom)), bodyTopPx + minBodyPx)
            drawRect(
                color = color,
                topLeft = Offset(cx - bw / 2f, bodyTopPx),
                size = Size(bw, bodyBottomPx - bodyTopPx),
            )
            // Volume: bottom band, height = fraction of the window max.
            if (maxVolume != null) {
                val barHeight = volumeHeight * candleVolumeFraction(candle, maxVolume)
                if (barHeight > 0f) {
                    drawRect(
                        color = color.copy(alpha = com.bawa.wallet.ui.theme.AlphaTokens.ChartGrid),
                        topLeft = Offset(cx - bw / 2f, size.height - barHeight),
                        size = Size(bw, barHeight),
                    )
                }
            }
            // G10: the scrubbed candle's outline (price area;
            // the volume band below stays untinted).
            if (timeAxis && selectedIndex == i) {
                val outlinePad = SizeTokens.ChartLineStroke.toPx()
                drawRect(
                    color = selectedColor,
                    topLeft = Offset(cx - bw / 2f - outlinePad, y(n(shape.wickTop))),
                    size = Size(
                        bw + outlinePad * 2,
                        maxOf(y(n(shape.wickBottom)) - y(n(shape.wickTop)), minBodyPx),
                    ),
                    style = Stroke(width = SizeTokens.ChartLineStrokeThin.toPx()),
                )
            }
        }
    }
}
