package com.bawa.wallet.ui

/**
 * Batch 13 (Worker B): home rows must not reorder under the
 * finger while a refresh is updating.
 *
 * The batch-12 perf drive observed the defect live: after
 * unlock the hero painted first, then balances/prices landed
 * leg by leg (EVM, then the ~18s non-EVM fan-out), the value
 * sort re-ran on every publish, and a tap aimed at one row
 * landed on APT, then BTC, as the order moved underneath it.
 * Figures updating in place are honest and welcome; rows
 * swapping places mid-refresh are not — the row the user is
 * reaching for must stay where they saw it.
 *
 * The rule: while [refreshing] is true, the display order is
 * the order captured when the refresh started (or the first
 * non-empty order, when a cold load starts with no rows).
 * Values on each row still update live. When the refresh
 * settles ([refreshing] false) the frozen order is released
 * and the list takes its true sorted order in one move.
 *
 * Rows that appear mid-refresh (a newly read chain, an added
 * token) append after the frozen rows in sorted order — they
 * never insert into, and so never shift, the rows already on
 * screen. Rows that disappear (hidden, removed) simply drop
 * out; unhiding one mid-refresh returns it to its frozen
 * slot. An explicit user re-sort or account switch is NOT
 * frozen: the caller keys the frozen state on address + sort
 * mode, so either change recaptures immediately in the new
 * order the user just asked for.
 *
 * Pure id-list decisions, JVM-pinned in
 * ContinuationBatch13WorkerBTest, in the HomeListPolicy
 * pattern. HomePolicy itself is untouched (Worker A's
 * policy-i18n surface this batch).
 */
object HomeRowStability {

    /**
     * The frozen order to hold for the next composition.
     * Settled ([refreshing] false) releases the freeze; a
     * refresh with no freeze yet captures the first non-empty
     * sorted order it sees; an existing freeze is kept
     * verbatim for the whole refresh, whatever lands.
     */
    fun nextFrozen(
        sortedIds: List<String>,
        refreshing: Boolean,
        frozenIds: List<String>?,
    ): List<String>? = when {
        !refreshing -> null
        frozenIds != null -> frozenIds
        sortedIds.isEmpty() -> null
        else -> sortedIds
    }

    /**
     * The ids in display order. Not refreshing, or no freeze
     * captured yet: the true sorted order. Refreshing with a
     * freeze: frozen rows that still exist, in frozen order,
     * then any new rows in sorted order.
     */
    fun displayOrder(
        sortedIds: List<String>,
        refreshing: Boolean,
        frozenIds: List<String>?,
    ): List<String> {
        if (!refreshing || frozenIds.isNullOrEmpty()) return sortedIds
        val present = sortedIds.toSet()
        val frozenPresent = frozenIds.filter { it in present }
        val frozenSet = frozenPresent.toSet()
        val appended = sortedIds.filter { it !in frozenSet }
        return frozenPresent + appended
    }
}
