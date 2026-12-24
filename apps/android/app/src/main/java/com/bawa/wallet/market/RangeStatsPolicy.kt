package com.bawa.wallet.market

import java.math.BigDecimal

/**
 * SIMP (token-detail enrichment): the visible chart series'
 * own extremes, for the token page's Market section. The
 * figures are derived from data already on the page — the
 * GeckoTerminal OHLCV series the chart itself draws — never
 * from a second source and never estimated:
 *
 *  - Candles win when the page holds them: a candle's high
 *    and low are the pool's true traded extremes for its
 *    interval, which a close-only line cannot see.
 *  - The line series is the fallback: its extremes are the
 *    highest and lowest CLOSES, which is all a close series
 *    can honestly claim.
 *  - Fewer than two points is not a range: null, and the
 *    section omits the rows rather than printing one price
 *    twice as a "range".
 *
 * Callers gate the rows on the chart pool being the stats
 * pool (the PR-2 volume-delta gate), so the extremes are
 * always the named pool's own.
 */
object RangeStatsPolicy {

    data class Extremes(val high: BigDecimal, val low: BigDecimal)

    fun extremes(
        points: List<ChartPoint>,
        candles: List<Candle>,
    ): Extremes? {
        val extremes = when {
            candles.size >= 2 -> Extremes(
                high = candles.maxOf { it.high },
                low = candles.minOf { it.low },
            )
            points.size >= 2 -> Extremes(
                high = points.maxOf { it.close },
                low = points.minOf { it.close },
            )
            else -> return null
        }
        // BH-507: a flat/synthetic series (high == low, often
        // exactly the current price) is not a range — omit it
        // rather than print a suspicious low.
        return extremes.takeIf { it.high > it.low }
    }

    /** The range's short name, for the fact labels
     *  ("High (24h)"). */
    fun rangeLabel(range: ChartRange): String = when (range) {
        ChartRange.H24 -> "24h"
        ChartRange.D7 -> "7d"
        ChartRange.D30 -> "30d"
    }

    /**
     * BH-506: the header % for the SELECTED range. 24H
     * keeps the pair's own changeH24 (authoritative for
     * that window); 7D/30D compute from the series on
     * screen, first close to last close — before, the
     * header stayed the 24H figure under a 30D chart
     * (BTC 30D drawdown under "▲ +4.19%"). Null when the
     * series cannot state it (caller falls back to the
     * labelled 24H figure, never an unlabelled one).
     */
    fun rangeChangePct(
        points: List<ChartPoint>,
        range: ChartRange,
        changeH24: BigDecimal?,
    ): BigDecimal? {
        if (range == ChartRange.H24) return changeH24
        val sorted = points.sortedBy { it.epochSeconds }
        if (sorted.size < 2) return null
        val first = sorted.first().close
        val last = sorted.last().close
        if (first.signum() <= 0) return null
        return last.subtract(first)
            .multiply(BigDecimal(100))
            .divide(first, 6, java.math.RoundingMode.HALF_UP)
    }

    /** The label that must ride [rangeChangePct]'s figure:
     *  the selected range when the figure is that range's,
     *  else 24H for the fallback figure. */
    fun rangeChangeLabel(
        range: ChartRange,
        hasRangeChange: Boolean,
    ): String = if (hasRangeChange) {
        when (range) {
            ChartRange.H24 -> "24H"
            ChartRange.D7 -> "7D"
            ChartRange.D30 -> "30D"
        }
    } else {
        "24H"
    }
}
