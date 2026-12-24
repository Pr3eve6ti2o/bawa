package com.bawa.wallet.data

/**
 * ANATOMYFIX Batch C (VH-646, VH-302/633): when a failed
 * balance read may evict the cached row.
 *
 * AUD-022 eviction exists for one case: the chain ANSWERED
 * and a sub-call failed to decode — the stale row must not
 * pose as freshly fetched. The shipped fallback applied the
 * same eviction to transport failure: offline, Multicall3
 * failed, the individual native/token reads failed, and
 * every cached row on every chain was deleted. The next
 * rebuild then published a $0.00 total (VH-646: total
 * ≥$2,585 → ≥<$0.01 → ≥$0.00 in airplane mode, allocation
 * gone) and the cache that cache-first paint depends on
 * was destroyed by the very refresh that could not run.
 *
 * Rule: evict only on evidence the chain is reachable.
 * - Multicall3 answered, a leg failed to decode: evict
 *   that leg (AUD-022, unchanged).
 * - Fallback: a failed read evicts only when another read
 *   in the same fallback succeeded, proving reachability.
 *   Native failed + every token failed (or no tokens) is
 *   indistinguishable from offline: keep every cached row,
 *   report the chain failed, let the stale/failed banner
 *   carry the honesty — last-known figures, never $0.
 */
object BalanceRefreshPolicy {

    /** Multicall3 answered; a failed leg's stale row evicts. */
    fun evictAfterMulticallLegFailure(): Boolean = true

    /**
     * Fallback leg failure: evict the stale row only when
     * [anyReadSucceeded] proves the chain answered during
     * this fallback. All-reads-failed keeps the cache.
     */
    fun evictAfterFallbackFailure(anyReadSucceeded: Boolean): Boolean =
        anyReadSucceeded
}
