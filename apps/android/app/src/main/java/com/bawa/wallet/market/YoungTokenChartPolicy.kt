package com.bawa.wallet.market

/**
 * Mega token-chart: young-token (pump.fun launch) chart
 * granularity. A minutes-old bonding-curve pool has ONE
 * 15-minute GeckoTerminal candle — the H24/D7/D30 nominal
 * buckets cannot plot it, and the old walk only retried
 * finer after a single-point answer with no failure
 * anywhere. Live-probed 19 Dec 2026 on a fresh pump.fun
 * pool: minute/15 = 1 candle, minute/5 = 1, minute/1 = 2
 * within minutes of launch; GT indexes the bonding-curve
 * pool itself, so trade-time granularity since launch —
 * the pump.fun platform's own chart shape — is available
 * keyless. No pump.fun frontend/official API is used:
 * the frontend routes are unofficial (404 live-probed,
 * bot-challenged) and the official API needs an embedded
 * key, which this wallet never carries.
 *
 * Rule: when the pair's stated creation is younger than
 * the range's nominal window can plot, fetch minute
 * buckets sized to the pair's age first; the normal walk
 * remains the fallback. Unknown creation = normal walk
 * (youth is never guessed).
 */
object YoungTokenChartPolicy {

    /** GT minute aggregate for a pair of [ageSeconds], or null for the nominal walk. */
    fun minuteAggregate(ageSeconds: Long): Int? = when {
        ageSeconds < 0L -> null
        // Under ~96 minutes: 1-minute buckets fill the plot.
        ageSeconds < 96L * 60L -> 1
        // Under ~8 hours: 5-minute buckets (96 x 5m).
        ageSeconds < 8L * 3600L -> 5
        // Under ~24 hours: 15-minute is already the H24
        // nominal; D7/D30 nominal buckets (4h/1d) still
        // cannot plot a sub-day token, so 15m serves them.
        ageSeconds < 24L * 3600L -> 15
        else -> null
    }

    /**
     * The aggregate to fetch first for [range] given the
     * pair creation stamp, or null when the nominal range
     * buckets already fit the pair's age. H24's nominal is
     * minute/15, so a 12-hour pair needs no finer fetch
     * there; D7 (hour/4) and D30 (day/1) do.
     */
    fun firstAggregate(
        pairCreatedAtMillis: Long?,
        range: ChartRange,
        nowMillis: Long,
    ): Int? {
        val created = pairCreatedAtMillis?.takeIf { it > 0L } ?: return null
        val ageSeconds = (nowMillis - created) / 1000L
        val aggregate = minuteAggregate(ageSeconds) ?: return null
        val nominalSeconds = when (range) {
            ChartRange.H24 -> 15L * 60L
            ChartRange.D7 -> 4L * 3600L
            ChartRange.D30 -> 24L * 3600L
        }
        return aggregate.takeIf { it * 60L < nominalSeconds }
    }
}
