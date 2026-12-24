package com.bawa.wallet.swap

import java.math.BigDecimal

/**
 * CMP-02/R8 (11 Dec 2026 probe round) — net-of-gas route
 * ranking for the existing LI.FI multi-route surface.
 *
 * The shipped [SwapService.rankQuotes] sorts on gross
 * `toAmountUsd` only: a route quoting $100.00 out with
 * $2.00 of gas outranks a route quoting $99.50 out with
 * $0.10 of gas, although the user keeps $98.00 from the
 * first and $99.40 from the second. Gas and on-top fees
 * are paid by the user in addition to the swap amount, so
 * the ranking figure must subtract them.
 *
 * Net value of a quote, in USD:
 *
 *   toAmountUsd − gasCostUsd − feesOnTopUsd
 *
 * where feesOnTop is [SwapQuote.feesOnTopUsd] (only
 * `included = false` fee lines; included fees are already
 * netted inside toAmount by LI.FI and are never subtracted
 * again — the documented double-count trap).
 *
 * Unknown stays unknown (AUD-003/AUD-067 discipline): if
 * the output value, the gas figure, or any on-top fee's
 * USD value is missing, the net is null — never zero and
 * never a partial sum dressed as a total. A quote with an
 * unknown net is never ranked above a quote with a known
 * net and is never the auto-selected best; it keeps its
 * input position among the unknown-net quotes, after all
 * known-net quotes, so it remains a visible alternative
 * the user can pick through the existing worse-quote diff
 * gate ([RouteSelectionPolicy.decision]).
 *
 * The R9 shortfall rule is preserved on the net figure:
 * known-net quotes strictly below 50% of the best known
 * net are dropped (exactly half is kept), but only when
 * the best net is positive — a percentage of a zero or
 * negative best is meaningless, so then ordering alone
 * applies. Unknown-net quotes are not dropped by the rule:
 * absence of a measurement is not a measurement of zero.
 *
 * Wired 11 Dec 2026 (integration batch):
 * [RouteSelectionPolicy.rankAndCap] delegates here, and
 * the swap review labels unknown-net routes ("net
 * unknown", never "Best") and shows the net figure on
 * known-net rows.
 */
object NetOfGasRanking {

    /**
     * The USD value the user keeps from [quote] after gas
     * and on-top fees, or null when any input to that
     * figure is unknown.
     */
    fun netValueUsd(quote: SwapQuote): BigDecimal? {
        val toUsd = quote.toAmountUsd ?: return null
        val gasUsd = quote.gasCostUsd ?: return null
        // An on-top fee with no USD value makes the total
        // unknown: feesOnTopUsd() would silently skip it
        // and overstate the net (the DL-202 partial-sum
        // trap, applied to fees).
        if (quote.feeCosts.any { !it.included && it.amountUsd == null }) return null
        return toUsd + (quote.extraReceivedUsd ?: BigDecimal.ZERO) - gasUsd - quote.feesOnTopUsd()
    }

    /**
     * Ranked routes: known-net first (net descending, ties
     * broken by higher minimum received, then input order),
     * shortfall-dropped per the header rule, then
     * unknown-net quotes in input order. Capped at [cap]
     * when cap is positive.
     */
    fun rank(
        quotes: List<SwapQuote>,
        cap: Int = RouteSelectionPolicy.MAX_ROUTES_KEPT,
    ): List<SwapQuote> {
        if (quotes.isEmpty()) return quotes
        val indexed = quotes.withIndex().toList()
        // SA-06: net computed once and carried, never
        // force-unwrapped after a separate null filter.
        val known = indexed.mapNotNull { entry ->
            netValueUsd(entry.value)?.let { entry to it }
        }
        val unknown = indexed.filter { netValueUsd(it.value) == null }
        val sortedKnown = known.sortedWith(
            compareByDescending<Pair<IndexedValue<SwapQuote>, BigDecimal>> { it.second }
                .thenByDescending { it.first.value.toAmountMin }
                .thenBy { it.first.index },
        )
        val bestNet = sortedKnown.firstOrNull()?.second
        val keptKnown = if (bestNet != null && bestNet.signum() > 0) {
            // Keep iff net × 10_000 ≥ best × (10_000 − MAX_SHORTFALL_BPS),
            // the rankQuotes arithmetic on the net figure.
            val floorTimes = bestNet.multiply(
                BigDecimal(10_000 - SwapService.MAX_SHORTFALL_BPS),
            )
            sortedKnown.filter { (_, net) ->
                net.multiply(BigDecimal(10_000)) >= floorTimes
            }
        } else {
            sortedKnown
        }
        val ranked = keptKnown.map { it.first.value } + unknown.map { it.value }
        return if (cap > 0) ranked.take(cap) else ranked
    }

    /**
     * The route that may be auto-selected as best: the
     * highest known net, or null when no quote's net is
     * known (the caller must then not claim a best).
     */
    fun best(quotes: List<SwapQuote>): SwapQuote? =
        rank(quotes, cap = 0).firstOrNull { netValueUsd(it) != null }
}
