package com.bawa.wallet.swap

import java.math.BigInteger

/**
 * G16 (audit §1.4 W1/W3, §3.8): the swap form's pure rules —
 * the working flip, the percentage shortcuts, and the
 * CTA-disable reason slot. All three are presentation rules
 * over values the app already sources; none of them touches
 * quote validation or execution.
 */
object SwapFlipPolicy {

    /**
     * §3.8's guardrails, verbatim in effect: the flip swaps the
     * two sides' identities; a side whose token is not
     * selectable on the other side CLEARS rather than
     * substituting a different token. VH-706 (anatomy B,
     * Bawa): the typed amount IS preserved across the
     * flip — deleting it read as a defect. Safety is carried
     * by the gates, not by erasure: the quote is invalidated
     * and over-balance/review re-evaluate for the new pair.
     *
     * [fromKeys] / [toKeys] are the selectable identities on
     * each side (held assets for From; the receive list for To).
     */
    fun flip(
        fromKey: SwapTokenKey?,
        toKey: SwapTokenKey?,
        fromKeys: Set<SwapTokenKey>,
        toKeys: Set<SwapTokenKey>,
    ): Pair<SwapTokenKey?, SwapTokenKey?> {
        val newFrom = toKey?.takeIf { candidate -> fromKeys.any { it.sameToken(candidate) } }
        val newTo = fromKey?.takeIf { candidate -> toKeys.any { it.sameToken(candidate) } }
        // The two results can only collide if the inputs already
        // named the same token on both sides, which the picker's
        // exclusion makes impossible; guard anyway.
        if (newFrom != null && newTo != null && newFrom.sameToken(newTo)) {
            return newFrom to null
        }
        return newFrom to newTo
    }
}

object SwapShortcutPolicy {

    /**
     * A percentage of a raw balance, floored to whole units
     * (BigInteger division truncates toward zero; balances are
     * non-negative, so this is a floor). The caller chooses the
     * base: the token balance for a token pay asset, or the
     * gas-aware maximum (SendService.maxSendableNative) for the
     * native asset — when that figure cannot be sourced the
     * caller disables the shortcuts instead of guessing a
     * reserve (GPT-04 §1.1).
     */
    fun percentOf(baseRaw: BigInteger, percent: Int): BigInteger {
        require(percent in 1..100) { "percent out of range: $percent" }
        if (baseRaw.signum() <= 0) return BigInteger.ZERO
        return baseRaw.multiply(BigInteger.valueOf(percent.toLong()))
            .divide(BigInteger.valueOf(100))
    }
}


object SwapReceiveFigurePolicy {

    /**
     * The receive panel's no-figure mark — the same rendering
     * the panel already uses when it holds no quote at all.
     */
    const val NO_FIGURE = "—"

    /**
     * AUD-101 (UI2-6): the YOU RECEIVE panel's headline figure.
     * A quote the freshness machine has marked EXPIRED no
     * longer lends the panel its figure: the panel reverts to
     * [NO_FIGURE], exactly the state it shows when it holds no
     * usable figure, so a stale receive amount is never read as
     * current at the top of the form. FRESH and BUFFER render
     * the formatted figure unchanged — the UI pass scopes this
     * to EXPIRED only (in BUFFER the freshness line counts the
     * seconds down and Confirm is already disabled). Reverting
     * to the mark is the plan's pinned choice over prefixing
     * the figure with an approximation sign: the sign would
     * keep the stale number on screen as approximately
     * current, which is the register's complaint softened, not
     * removed. The formatted figure is injected so the policy
     * stays UI-free.
     */
    fun panelFigure(
        formattedFigure: String?,
        freshness: QuoteFreshness.State,
    ): String =
        if (freshness == QuoteFreshness.State.EXPIRED) NO_FIGURE
        else formattedFigure ?: NO_FIGURE
}
