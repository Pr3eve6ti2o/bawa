package com.bawa.wallet.market

/**
 * DEEPTEST D: live refresh discipline for an open token page
 * (EVM detail and SPL detail alike).
 *
 * Before this, a token page loaded its stats + chart once on
 * entry (and on range switch / Retry / pull-to-refresh) and
 * then sat still — a memecoin page left open showed a price
 * and chart that aged silently, with freshness badges whose
 * thresholds (5 / 15 minutes) were far too lax to say so.
 *
 * The page now re-runs its one loader every
 * [REFRESH_INTERVAL_MILLIS] while it is on screen (the
 * composition owns the loop, so leaving the page stops it —
 * no background polling, no extra request path). A refresh
 * that fails or answers empty keeps the last-good snapshot
 * badged as failed rather than blanking the page; data older
 * than [STALE_AFTER_MILLIS] (two missed intervals plus slack)
 * must say it is stale, with its own fetch time.
 */
object LiveChartPolicy {

    /** How often an open token page re-runs its market loader. */
    const val REFRESH_INTERVAL_MILLIS: Long = 45_000L

    /** Age past which shown market data must badge itself stale. */
    const val STALE_AFTER_MILLIS: Long = 2 * REFRESH_INTERVAL_MILLIS + 15_000L

    /**
     * True when data fetched at [fetchedAtMillis] is too old to
     * present as live. A null fetch time means no data landed —
     * that is the no-data state, not staleness, so it is false.
     */
    // B7-04: a future fetch stamp is stale, not live-forever.
    fun isStale(fetchedAtMillis: Long?, nowMillis: Long): Boolean =
        fetchedAtMillis != null &&
            (nowMillis < fetchedAtMillis ||
                nowMillis - fetchedAtMillis > STALE_AFTER_MILLIS)

    /**
     * Whether a refresh outcome may replace the snapshot on
     * screen: a fresh stats answer always may; a failed or
     * answered-empty refresh may not blank a page that already
     * holds stats — the last-good snapshot stays, badged.
     */
    fun keepLastGood(priorHasStats: Boolean, freshHasStats: Boolean): Boolean =
        priorHasStats && !freshHasStats
}
