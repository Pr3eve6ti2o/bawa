package com.bawa.wallet.market

import com.bawa.wallet.prices.PairPriceSanity
import java.math.BigDecimal

/**
 * QA-003: the chart series' consistency with the price the
 * page itself states. The chart pool and the price source
 * are different selections (a GeckoTerminal OHLCV series for
 * the stats payload's base-side pool, priced by that pool's
 * own denomination) and nothing checked them against each
 * other: a series on a ~$1 scale was plotted under a
 * $1,462.97 header — a wrong chart is worse than no chart,
 * the PairPriceSanity premise restated for series.
 *
 * The rule: the series' LAST close (its most recent price)
 * must sit within [PairPriceSanity.MAX_RATIO] of the
 * reference price in either direction — the same factor-2
 * band pool selection already uses. A reference that is
 * missing or non-positive judges nothing (the series
 * stands; there is no stated price to contradict), and an
 * empty series is trivially consistent (the page's no-data
 * state owns it). A non-positive last close, judged against
 * a stated price, is inconsistent: a dead price is not a
 * plottable series (DL-142). A discarded series renders the page's
 * neutral unavailable state, never a rescaled or averaged
 * substitute — the figures are the pool's or they are
 * absent.
 */
object ChartSeriesSanity {

    fun consistentWith(referenceUsd: BigDecimal?, closes: List<BigDecimal>): Boolean {
        val reference = referenceUsd?.takeIf { it.signum() > 0 } ?: return true
        val last = closes.lastOrNull() ?: return true
        // DEEP-FIX (DL-142): a non-positive LAST close is a dead
        // price, not a plottable series — inconsistent whenever
        // there is a stated price to judge it against. (Before,
        // the takeIf filtered it out and the series passed.)
        if (last.signum() <= 0) return false
        val band = PairPriceSanity.MAX_RATIO
        return last <= reference.multiply(band) &&
            last.multiply(band) >= reference
    }
}
