package com.bawa.wallet.market

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * QA2-003: the token page's degraded chart — the fallback the
 * page reaches for when the GeckoTerminal OHLCV leg produced
 * nothing plottable (the fetch failed after its retry, the
 * series came back empty, or the QA-003 sanity gate discarded
 * it as another scale's). The register's flagship case was
 * ETH itself sitting in "Chart unavailable for this token."
 * while its DexScreener stats rendered fine.
 *
 * The fallback series is built ONLY from the pair data the
 * page already fetched for its price (the [PairStats] from
 * DexScreener): the stats price is "now", and each recorded
 * price-change window (h24 / h6 / h1) inverts to the price at
 * that window's start — priceThen = priceNow / (1 + pct/100).
 * Every point is a figure the payload itself states, anchored
 * to the page's own price, so the series is on the token's
 * scale by construction. It is coarse (four checkpoints) and
 * it is honest: no interpolated intraday path is invented.
 *
 * Windows are 24h-bounded, so the fallback exists only for
 * the H24 range — a 24h series under a 7D/30D selection would
 * mislabel the axis, and those ranges keep the honest
 * unavailable state. Any missing window, a non-positive
 * price, or a window whose divisor is non-positive (a
 * recorded fall of 100% or more) voids the whole fallback:
 * a partial reconstruction is never published.
 *
 * Batch 8 age gate: DexScreener states a minutes-old
 * pump.fun pair's change identically on every window
 * (live 19 Dec: 71-second-old pair, m5=h1=h6=h24=-32.72%)
 * — that figure is since-launch, not since-24h-ago.
 * Inverting it at a -24h timestamp fabricated a day of
 * history for a token younger than the window. A
 * checkpoint is now published only when its window start
 * is at/after the pair's stated creation; a pair younger
 * than 1h yields no fallback at all (the too-new state
 * owns the page), a 2h pair yields its honest h1
 * checkpoint + now. Unknown creation keeps the legacy
 * shape — youth cannot be proved from silence.
 */
object ChartFallbackPolicy {

    fun fallbackPoints(
        stats: PairStats,
        range: ChartRange,
        nowEpochSeconds: Long,
    ): List<ChartPoint> {
        if (range != ChartRange.H24) return emptyList()
        val price = stats.priceUsd
        if (price.signum() <= 0) return emptyList()
        val h24 = stats.changeH24 ?: return emptyList()
        val h6 = stats.changeH6 ?: return emptyList()
        val h1 = stats.changeH1 ?: return emptyList()
        fun priceAt(changePct: BigDecimal, secondsAgo: Long): ChartPoint? {
            val divisor = BigDecimal.ONE + changePct.movePointLeft(2)
            if (divisor.signum() <= 0) return null
            return ChartPoint(
                nowEpochSeconds - secondsAgo,
                // DEEPTEST D: significant figures, not a fixed
                // 10-place scale — a sub-1e-10 memecoin price
                // divided at scale 10 collapsed to zero points.
                price.divide(divisor, java.math.MathContext(18, RoundingMode.HALF_UP)),
            )
        }
        val createdSeconds = stats.pairCreatedAtMillis
            ?.takeIf { it > 0 }?.div(1000)
        fun windowKnown(secondsAgo: Long): Boolean =
            createdSeconds == null ||
                nowEpochSeconds - secondsAgo >= createdSeconds
        val points = listOfNotNull(
            if (windowKnown(86_400L)) {
                priceAt(h24, 86_400L) ?: return emptyList()
            } else {
                null
            },
            if (windowKnown(21_600L)) {
                priceAt(h6, 21_600L) ?: return emptyList()
            } else {
                null
            },
            if (windowKnown(3_600L)) {
                priceAt(h1, 3_600L) ?: return emptyList()
            } else {
                null
            },
            ChartPoint(nowEpochSeconds, price),
        )
        // One checkpoint + now is a chart; now alone is not.
        return if (points.size >= 2) points else emptyList()
    }
}
