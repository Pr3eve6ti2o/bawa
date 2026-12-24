package com.bawa.wallet.prices

import java.math.BigDecimal

/**
 * S8: in-memory TTL cache for 24h price changes.
 *
 * The discipline this enforces: a change figure is shown only
 * when a source actually returned it, and the network is asked
 * at most once per [TTL_MS] window per wanted set — a portfolio
 * refresh never fans out into per-row requests. A failed fetch
 * stores nothing, so the next refresh retries and the rows
 * simply show no figure meanwhile (never a stale number
 * presented as fresh: once the window lapses, [get] misses).
 *
 * The staleness decision is a pure companion function so the
 * boundary is unit-testable without a clock.
 */
class ChangeCache<K>(
    private val ttlMillis: Long = TTL_MS,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private var values: Map<K, BigDecimal> = emptyMap()
    private var wantedKey: Set<K>? = null
    private var fetchedAtMillis: Long = 0L

    /** The cached values when [key] matches and the entry is fresh; null otherwise. */
    @Synchronized
    fun get(key: Set<K>): Map<K, BigDecimal>? =
        if (wantedKey == key && isFresh(fetchedAtMillis, nowMillis(), ttlMillis)) {
            values
        } else {
            null
        }

    @Synchronized
    fun put(key: Set<K>, newValues: Map<K, BigDecimal>) {
        wantedKey = key
        values = newValues
        fetchedAtMillis = nowMillis()
    }

    companion object {
        /** Staleness window: changes are refetched at most once per 5 minutes. */
        const val TTL_MS = 5L * 60 * 1000

        /** Pure: an entry fetched at [fetchedAtMillis] is fresh at [nowMillis]. */
        fun isFresh(fetchedAtMillis: Long, nowMillis: Long, ttlMillis: Long): Boolean =
            // B7 audit: a future fetch stamp (wall clock moved
            // back) is stale, not fresh-forever — the negative
            // age used to pass the TTL test indefinitely.
            fetchedAtMillis > 0L && nowMillis >= fetchedAtMillis &&
                nowMillis - fetchedAtMillis < ttlMillis
    }
}
