package com.bawa.wallet.market

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * G10: chart scrubbing policy (GPT wave-2 slice §3, adopted as
 * judged right). The chart's time axis is the series' own
 * bucket span — first bucket start to last bucket end — so a
 * touch fraction maps to a TIME, and the selection snaps to
 * the nearest RECORDED bucket. Nothing is interpolated: a
 * touch that lands more than [GAP_FACTOR] bucket-steps from
 * every recorded point is a gap, and the readout says so
 * ("No quote") instead of dressing the nearest point up as
 * the touched one. This is the V2 rock-still rule applied to
 * history: figures shown are figures the source returned.
 *
 * Bucket steps are the app's real fetch granularities
 * (ChartRange: minute×15, hour×4, day×1) — the same steps the
 * renderers use for time-weighted layout.
 */
object ChartScrubPolicy {

    /** A touch farther than this many steps from a point is a gap. */
    const val GAP_FACTOR: Double = 1.5

    /** Minimum spacing between scrub tick haptics (spec §3). */
    const val TICK_MIN_INTERVAL_MS: Long = 60L

    fun bucketStepSeconds(range: ChartRange): Long = when (range) {
        ChartRange.H24 -> 900L
        ChartRange.D7 -> 14_400L
        ChartRange.D30 -> 86_400L
    }

    /**
     * Batch 8: the step a SERIES actually carries. A
     * minutes-old token charts from the 1-minute finer
     * retry inside every range, and CoinGecko series have
     * their own spacing — laying those out on the range's
     * nominal step (up to a day for D30) compressed the
     * line into the plot's left edge and called real
     * buckets gaps. Effective step = the median recorded
     * spacing, never coarser than the range step (a sparse
     * hourly series under H24 keeps the 900s gap rule).
     */
    fun effectiveStepSeconds(timestamps: List<Long>, range: ChartRange): Long {
        val nominal = bucketStepSeconds(range)
        val deltas = timestamps.zipWithNext { a, b -> b - a }
            .filter { it > 0 }.sorted()
        if (deltas.isEmpty()) return nominal
        return minOf(nominal, deltas[deltas.size / 2])
    }

    /**
     * Axis span for a line series: first recorded point → last
     * recorded point. Mega token-chart: the old "+ one bucket"
     * span put the last point at (span-step)/span of the plot —
     * invisible at 96 points, but a young token's 2-point series
     * ended at 50% width and a 5-point series at 80%, reading as
     * a broken half-chart. Line points are instants, not buckets;
     * candles keep the bucket-end span below. Scrub mapping and
     * rendering share this span, so they stay in agreement.
     */
    fun lineSpanSeconds(points: List<ChartPoint>, range: ChartRange): Long {
        if (points.size < 2) return 0L
        val span = points.last().epochSeconds - points.first().epochSeconds
        return if (span > 0L) span else effectiveStepSeconds(
            points.map { it.epochSeconds }, range,
        )
    }

    /**
     * Mega token-chart (CELO dots): indices `i` where the gap
     * before point `i` exceeds the segment threshold and the
     * renderer must draw a DASHED bridge from `i-1` to `i`.
     * Every gap bridges — the old ≤4-bucket cap left sparse
     * series (thin GT pools: CELO's mispriced pool live-probed
     * 25 singleton segments over 55.5 h) as floating dots over
     * white holes. Dashed = no reported quote in between, so
     * bridging a long hole stays honest; solid line is still
     * drawn only inside a segment, and scrubbing a hole still
     * answers "No quote" ([pickLine]).
     */
    fun bridgeGapIndices(
        points: List<ChartPoint>,
        bucketStepSeconds: Long,
    ): List<Int> {
        if (points.size < 2 || bucketStepSeconds <= 0L) return emptyList()
        val threshold = bucketStepSeconds * GAP_FACTOR
        return (1 until points.size).filter { i ->
            (points[i].epochSeconds - points[i - 1].epochSeconds)
                .toDouble() > threshold
        }
    }

    /** Axis span for a candle series: first bucket start → last bucket end. */
    fun candleSpanSeconds(candles: List<Candle>, range: ChartRange): Long {
        if (candles.size < 2) return 0L
        return candles.last().epochSeconds - candles.first().epochSeconds +
            effectiveStepSeconds(candles.map { it.epochSeconds }, range)
    }

    /** The time a horizontal fraction of the plot width names. */
    fun timeAtFraction(firstTsSeconds: Long, spanSeconds: Long, fraction: Float): Long =
        firstTsSeconds + (spanSeconds * fraction.coerceIn(0f, 1f).toDouble()).toLong()

    sealed interface LinePick {
        data class Selected(val index: Int) : LinePick
        data class Gap(val atSeconds: Long) : LinePick
        data object Empty : LinePick
    }

    /**
     * Snap a target time to the nearest recorded line point, or
     * call it a gap when the nearest point is more than
     * [GAP_FACTOR] steps away.
     */
    /**
     * RECHECK F1: the drawn line segments (index ranges) for a
     * gap-aware series. A segment of one point is a recorded
     * quote with no neighbour inside the gap threshold — the
     * renderer must still draw it (as a dot), or sparse series
     * render as mostly-empty plots. Pure, so the segmentation
     * the Canvas uses is JVM-pinned.
     */
    fun lineSegments(points: List<ChartPoint>, range: ChartRange): List<IntRange> =
        lineSegmentsWithStep(
            points,
            effectiveStepSeconds(points.map { it.epochSeconds }, range),
        )

    fun lineSegmentsWithStep(points: List<ChartPoint>, bucketStepSeconds: Long): List<IntRange> {
        if (points.isEmpty()) return emptyList()
        val threshold = bucketStepSeconds * GAP_FACTOR
        val segments = mutableListOf<IntRange>()
        var start = 0
        for (i in 1 until points.size) {
            if ((points[i].epochSeconds - points[i - 1].epochSeconds).toDouble() > threshold) {
                segments += start until i
                start = i
            }
        }
        segments += start until points.size
        return segments
    }

    /**
     * RECHECK F1: pick for the QA2-003 checkpoint fallback
     * series (24h/6h/1h/now). Those points are not hourly
     * buckets, so the bucket gap rule would call most of the
     * plot "No quote" and gap-breaking left only the final
     * segment drawn. The coarse series snaps to its nearest
     * checkpoint instead — the checkpoints are the series.
     */
    fun pickCoarseLine(points: List<ChartPoint>, targetSeconds: Long): LinePick {
        if (points.isEmpty()) return LinePick.Empty
        var best = 0
        var bestDist = Long.MAX_VALUE
        points.forEachIndexed { i, p ->
            val d = abs(p.epochSeconds - targetSeconds)
            if (d < bestDist) { bestDist = d; best = i }
        }
        return LinePick.Selected(best)
    }

    fun pickLine(points: List<ChartPoint>, range: ChartRange, targetSeconds: Long): LinePick {
        if (points.isEmpty()) return LinePick.Empty
        var best = 0
        var bestDist = Long.MAX_VALUE
        points.forEachIndexed { i, p ->
            val d = abs(p.epochSeconds - targetSeconds)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        val threshold = (effectiveStepSeconds(
            points.map { it.epochSeconds }, range,
        ) * GAP_FACTOR).toLong()
        return if (bestDist > threshold) LinePick.Gap(targetSeconds) else LinePick.Selected(best)
    }

    sealed interface CandlePick {
        /** [forming] marks the series' last bucket (still open). */
        data class Selected(val index: Int, val forming: Boolean) : CandlePick
        data class Gap(val atSeconds: Long) : CandlePick
        data object Empty : CandlePick
    }

    /**
     * The candle bucket CONTAINING the target time (bucket
     * start ≤ target < bucket start + step). A target outside
     * every recorded bucket — before the first, past the last
     * bucket's end, or inside a hole in the series — is a gap.
     */
    fun pickCandle(candles: List<Candle>, range: ChartRange, targetSeconds: Long): CandlePick {
        if (candles.isEmpty()) return CandlePick.Empty
        val step = effectiveStepSeconds(candles.map { it.epochSeconds }, range)
        candles.forEachIndexed { i, c ->
            if (targetSeconds >= c.epochSeconds && targetSeconds < c.epochSeconds + step) {
                return CandlePick.Selected(i, forming = i == candles.lastIndex)
            }
        }
        return CandlePick.Gap(targetSeconds)
    }

    /** Percent return of [selected] against the series' first value; null on a zero base. */
    fun returnVsFirst(first: BigDecimal, selected: BigDecimal): BigDecimal? {
        if (first.signum() == 0) return null
        return (selected - first)
            .multiply(BigDecimal(100))
            .divide(first, 4, RoundingMode.HALF_UP)
    }

    /** "+2.34%" / "-1.20%"; null in, null out. */
    fun formatReturn(pct: BigDecimal?): String? {
        if (pct == null) return null
        val scaled = pct.setScale(2, RoundingMode.HALF_UP)
        return (if (scaled.signum() >= 0) "+" else "") + scaled.toPlainString() + "%"
    }

    // ---------- BUGFIX B4b (CORE-380/RSRCH-270): a11y scrub ----------

    /** Next/previous stepped index, clamped; null on empty. */
    fun steppedIndex(current: Int?, delta: Int, size: Int): Int? {
        if (size <= 0) return null
        val base = current ?: if (delta > 0) -1 else size
        return (base + delta).coerceIn(0, size - 1)
    }

    /** "Point 3 of 24" — the Explore stepper's state words. */
    fun positionLabel(index: Int?, size: Int): String =
        if (index == null || size <= 0) {
            "No point selected"
        } else {
            "Point ${index + 1} of $size"
        }

    /**
     * The plot's content description: what it is, how to scrub
     * it without touch, and the current selection. TalkBack
     * users get the same readout the Explore stepper drives.
     */
    fun chartDescription(size: Int, index: Int?, readout: String?): String {
        if (size <= 0) return "Price chart, no data"
        val base = "Price chart, $size points. " +
            "Use the Previous point and Next point actions to explore."
        val selection = positionLabel(index, size)
        return if (readout != null) "$base $selection: $readout"
        else "$base $selection."
    }

    /** The ≥60 ms haptic gate for selection movement (spec §3). */
    fun shouldTick(lastTickAtMillis: Long, nowMillis: Long): Boolean =
        nowMillis - lastTickAtMillis >= TICK_MIN_INTERVAL_MS

    private val pointFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.UK)

    private val dayFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

    private val timeFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

    /** "Tue 3 Dec · 14:30" — a line point's bucket start. */
    fun formatTimestamp(epochSeconds: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        pointFormat.withZone(zone).format(Instant.ofEpochSecond(epochSeconds))

    /**
     * A candle bucket's label: H24 "Tue 3 Dec · 14:00–15:00",
     * D7 "Tue 3 Dec · 08:00–14:00", D30 "Tue 3 Dec" (the day
     * IS the bucket).
     */
    fun formatBucket(tsSeconds: Long, range: ChartRange, zone: ZoneId = ZoneId.systemDefault()): String {
        val start = Instant.ofEpochSecond(tsSeconds)
        return when (range) {
            ChartRange.D30 -> dayFormat.withZone(zone).format(start)
            else -> pointFormat.withZone(zone).format(start) + "–" +
                timeFormat.withZone(zone).format(Instant.ofEpochSecond(tsSeconds + bucketStepSeconds(range)))
        }
    }
}
