package com.bawa.wallet.prices

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * VU2: the pure shape policy behind the asset-row sparklines.
 *
 * The series is NOT a fetched price history. It is derived from
 * figures the app already sources: the DexScreener pair payload
 * PriceService downloads for prices/changes carries, per pair, a
 * `priceChange` block with the pair's real percent change over
 * several windows (m5, h1, h6, h24). For a change of c% over a
 * window, the price at the window's start was
 * `now / (1 + c/100)` — the same arithmetic PriceService already
 * treats as sourced for its quote-side price inversion
 * (priceUsd / priceNative). Normalised to now = 1, those window
 * starts are real checkpoints of the asset's own price path, in
 * time order, and the overall direction agrees with the S8 24h
 * pill by construction (the h24 checkpoint is the pill's own
 * figure). A window the pair doesn't carry contributes no
 * checkpoint; fewer than [MIN_CHECKPOINTS] usable windows means
 * no series at all — the row shows no sparkline, the same honest
 * absence as the S8 pill's. The token page's OHLCV chart remains
 * the full history; the sparkline is a shape indicator built
 * only from checkpoints a source actually reported.
 */
object SparklinePolicy {

    /** Windows in age order, oldest first — the series' x order. */
    enum class Window(val dexKey: String) {
        H24("h24"), H6("h6"), H1("h1"), M5("m5"),
    }

    /** Window checkpoints (besides "now") a series needs to exist. */
    const val MIN_CHECKPOINTS = 2

    /** Plotting cap for [downsample]. */
    const val MAX_POINTS = 24

    /**
     * The relative price at a window's start, now = 1:
     * `1 / (1 + changePercent/100)`. Null when the change is
     * −100% or worse — the price then was not positive, so there
     * is no honest checkpoint to draw.
     */
    fun relativePrice(changePercent: BigDecimal): BigDecimal? {
        val divisor = BigDecimal.ONE + changePercent.movePointLeft(2)
        if (divisor.signum() <= 0) return null
        return BigDecimal.ONE.divide(divisor, 10, RoundingMode.HALF_UP)
    }

    /**
     * The ordered relative series (oldest → newest, ending at
     * exactly 1 for "now") from a pair's window changes, or null
     * when fewer than [MIN_CHECKPOINTS] windows yield a usable
     * checkpoint. Windows are read in fixed age order regardless
     * of the map's own order.
     */
    fun series(windows: Map<Window, BigDecimal>): List<BigDecimal>? {
        val points = Window.entries.mapNotNull { window ->
            windows[window]?.let { relativePrice(it) }
        }
        if (points.size < MIN_CHECKPOINTS) return null
        return points + BigDecimal.ONE
    }

    /**
     * Min/max bucket downsampling: the first and last points
     * always survive, and each interior bucket contributes
     * its extremes in time
     * order, so a spike inside a bucket is never smoothed away.
     * Series at or under [cap] pass through untouched.
     */
    fun downsample(points: List<BigDecimal>, cap: Int = MAX_POINTS): List<BigDecimal> {
        // DEEP-FIX (DL-123): the cap contract at its boundary —
        // a cap of 0 (or less) keeps nothing, a cap of 1 keeps
        // the first point. (Before, both fell through to the
        // bucket path and returned at least first+last.)
        if (cap <= 0) return emptyList()
        if (cap == 1) return points.take(1)
        if (points.size <= cap || points.size < 3) return points
        val buckets = ((cap - 2) / 2).coerceAtLeast(1)
        val interior = points.subList(1, points.size - 1)
        val chunkSize = (interior.size + buckets - 1) / buckets
        val kept = mutableListOf<BigDecimal>()
        for (chunk in interior.chunked(chunkSize)) {
            val min = chunk.minOrNull() ?: continue
            val max = chunk.maxOrNull() ?: continue
            if (min == max) {
                kept += min
            } else if (chunk.indexOf(min) < chunk.indexOf(max)) {
                kept += min; kept += max
            } else {
                kept += max; kept += min
            }
        }
        return listOf(points.first()) + kept + listOf(points.last())
    }

    /** Series direction for colour: +1 up, −1 down, 0 flat (first vs last). */
    fun direction(points: List<BigDecimal>): Int {
        if (points.size < 2) return 0
        return points.last().compareTo(points.first())
    }
}
