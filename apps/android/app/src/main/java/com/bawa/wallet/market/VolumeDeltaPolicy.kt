package com.bawa.wallet.market

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * PR-2 (pipeline plan 2.5 ADAPT): the 24H pool-volume delta
 * vs the previous 24H period, computed ONLY from data a
 * keyless source already in the app carries — GeckoTerminal
 * hourly OHLCV candles, whose volume cells are the one
 * previous-period figure available. Trades and traders have
 * no previous-period keyless source, so no delta is computed
 * for them anywhere: their rows stay levels (the plan's own
 * fallback rule).
 *
 * The computation is deliberately strict, because the row it
 * feeds is labelled "vs prior 24h":
 *  - at least 48 candles, and the last 48 must be
 *    CONSECUTIVE hours (a gap means the windows are not the
 *    two days the label claims);
 *  - every candle in both windows carries a volume (a
 *    missing cell voids the delta rather than reading as
 *    zero volume);
 *  - the previous window's total must be positive (a
 *    percentage against zero is not a figure).
 * Anything less returns null and the page shows the level
 * alone. Both windows come from the SAME pool's candles, so
 * the percentage is internally consistent even though the
 * level beside it is the stats source's own figure.
 */
object VolumeDeltaPolicy {

    private const val WINDOW = 24
    private const val HOUR_SECONDS = 3600L

    /** Signed percent change, two decimals; null when the
     *  candles cannot honestly support it. */
    fun deltaPct(candles: List<Candle>): BigDecimal? {
        if (candles.size < WINDOW * 2) return null
        val window = candles.sortedBy { it.epochSeconds }.takeLast(WINDOW * 2)
        for (i in 1 until window.size) {
            if (window[i].epochSeconds - window[i - 1].epochSeconds != HOUR_SECONDS) {
                return null
            }
        }
        fun total(rows: List<Candle>): BigDecimal? {
            var sum = BigDecimal.ZERO
            for (row in rows) {
                sum += row.volume ?: return null
            }
            return sum
        }
        val previous = total(window.subList(0, WINDOW)) ?: return null
        val current = total(window.subList(WINDOW, WINDOW * 2)) ?: return null
        if (previous.signum() <= 0) return null
        return current.subtract(previous)
            .multiply(BigDecimal(100))
            .divide(previous, 2, RoundingMode.HALF_UP)
    }
}
