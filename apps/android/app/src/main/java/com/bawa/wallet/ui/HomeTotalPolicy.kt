package com.bawa.wallet.ui

import java.math.BigDecimal

/**
 * FIX-ALL Batch A (BH-307/610/707/805, BH-009/023/313,
 * BH-608): the ONE completeness decision behind the Home
 * hero total, so every load path labels the figure the
 * same way.
 *
 * Root causes this replaces (bughunt6h W5e): the hero was
 * a live sum of two independently-landing legs with no
 * "leg not loaded yet" state, so every partial publish
 * ($0.01 on unlock, the $1,908 -> $2,582 staircase) was
 * presented as the total; unknown non-EVM balances were
 * invisible to the unpriced count, so ~$2,440 could be
 * absent under a "1 unpriced" caption; and the ≥ /
 * "Priced subtotal" honesty appeared or vanished by load
 * path (BH-610).
 *
 * Rules:
 * - A derived account whose non-EVM leg has not landed
 *   yet (no entries) is INCOMPLETE — the EVM subtotal is
 *   a floor, never the total. A watch account has no
 *   non-EVM leg by design, so empty is complete there.
 * - An entry whose balance could not be read
 *   (balanceKnown = false) is incomplete AND counted,
 *   exactly like a nonzero holding with no price.
 * - Incomplete => the figure carries the floor marker and the caption
 *   says "Priced subtotal", on every path, every time.
 * - While incomplete, a previously settled complete
 *   total for the SAME account is held instead of
 *   collapsing to the partial sum (the figure is then
 *   last-known, so it carries no ≥ — ≥ would claim a
 *   floor the held figure may no longer be).
 * - Freshness older than [STALE_MILLIS] is stale and
 *   must say so; it never presents as live (BH-707/805).
 */
object HomeTotalPolicy {

    /** Older than this, "Updated HH:mm" alone is a lie by omission. */
    const val STALE_MILLIS: Long = 5L * 60_000L

    /** A refresh is due on entering Home past this age. */
    const val REFRESH_DUE_MILLIS: Long = 2L * 60_000L

    data class Completeness(
        /** True when some leg/holding is missing from the sum. */
        val incomplete: Boolean,
        /** Nonzero-unpriced + unknown-balance holdings. */
        val missingCount: Int,
        /** The non-EVM leg has not landed for a derived account. */
        val nonEvmPending: Boolean,
    )

    fun completeness(
        watching: Boolean,
        nonEvm: List<WalletViewModel.NonEvmUi>,
        evmUnpricedNonzero: Int,
    ): Completeness {
        val pending = !watching && nonEvm.isEmpty()
        val missingNonEvm = nonEvm.count { entry ->
            !entry.balanceKnown ||
                (entry.balanceRaw.signum() > 0 && entry.usdValue == null)
        }
        val missing = evmUnpricedNonzero + missingNonEvm
        return Completeness(
            incomplete = pending || missing > 0,
            missingCount = missing,
            nonEvmPending = pending,
        )
    }

    /**
     * The figure to display: the settled complete total is
     * held while a refresh is incomplete and the partial
     * sum would collapse below it. A partial sum ABOVE the
     * held figure is shown (it is a real floor, ≥-labelled
     * by the caller); a complete sum always replaces it.
     */
    fun displayTotal(
        combined: BigDecimal?,
        incomplete: Boolean,
        lastComplete: BigDecimal?,
    ): BigDecimal? {
        if (combined == null) return lastComplete
        if (!incomplete) return combined
        return if (lastComplete != null && combined < lastComplete) {
            lastComplete
        } else {
            combined
        }
    }

    /**
     * ANATOMYFIX VH-646/302: the figure worth holding is the
     * last SETTLED figure, not only a complete one. The
     * shipped caller recorded [displayTotal]'s hold value
     * only when completeness was full — with a permanent
     * "1 unpriced" holding that never happens, so the hold
     * was always null and an offline/partial refresh
     * collapsed the hero to the partial sum. Record the
     * combined figure whenever a refresh has settled
     * without failing (partial ≥ figures included: they are
     * the last-known floor); never record mid-refresh or
     * after a failed refresh, whose figure may already be
     * the collapsed one. Caller wiring (Portfolio, Batch A):
     * `recordSettled(combined, refreshing, refreshFailed)
     * ?.let { lastSettledTotal = it }`, then pass
     * lastSettledTotal as displayTotal's hold value.
     */
    fun recordSettled(
        combined: BigDecimal?,
        refreshing: Boolean,
        refreshFailed: Boolean,
    ): BigDecimal? =
        if (combined != null && !refreshing && !refreshFailed) combined else null

    /** True when [displayed] is the held last-complete figure. */
    fun isHeld(
        combined: BigDecimal?,
        displayed: BigDecimal?,
        incomplete: Boolean,
    ): Boolean = incomplete && displayed != null && displayed != combined

    /** Spec 23 Dec: no ≥ on price numbers. Incompleteness is
     *  carried by the caption + Data details one tap away. */
    fun floorPrefix(incomplete: Boolean, held: Boolean): String = ""

    fun isStale(lastSuccessAtMillis: Long?, nowMillis: Long): Boolean =
        lastSuccessAtMillis != null &&
            (nowMillis < lastSuccessAtMillis ||
                nowMillis - lastSuccessAtMillis > STALE_MILLIS)

    /** Entering Home with no success yet, or an old one, refreshes. */
    fun refreshDue(lastSuccessAtMillis: Long?, nowMillis: Long): Boolean =
        lastSuccessAtMillis == null ||
            nowMillis < lastSuccessAtMillis ||
            nowMillis - lastSuccessAtMillis > REFRESH_DUE_MILLIS

    /**
     * BH-608: a unified row's subtitle always has the same
     * anatomy — chain count then price (or the honest dash
     * when no price landed). Anatomy package (VH-102):
     * identity first on every Home row species, so the
     * one-line ellipsis eats the price, never the identity.
     */
    fun rowMetadata(priceText: String?, chainCountText: String): String =
        "$chainCountText · ${priceText ?: "—"}"
}
