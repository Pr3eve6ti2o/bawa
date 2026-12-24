package com.bawa.wallet.swap

/**
 * B5 (R8/R9) — route selection over a multi-route quote
 * list. Two decisions live here:
 *
 *  1. [rankAndCap] — the list the user is offered: the R9
 *     ranking rule on the NET figure ([NetOfGasRanking] —
 *     output USD minus gas and on-top fees, quotes strictly
 *     below 50% of the best known net dropped, unknown-net
 *     quotes kept after every known net and never labelled
 *     best by the review) capped at [MAX_ROUTES_KEPT] so
 *     the review stays a short list of real alternatives.
 *     Wired 11 Dec 2026 (integration batch) together with
 *     the review's unknown-net labelling; the gross
 *     [SwapService.rankQuotes] remains only as the pinned
 *     contrast in NetOfGasRanking's tests.
 *
 *  2. [decision] — what happens when the user picks a
 *     route other than the held one. A route pick is a
 *     quote replacement, so it inherits the G17 discipline
 *     exactly: an equal or better pick applies directly;
 *     a WORSE pick (per [QuoteDiffPolicy.isWorse] — lower
 *     expected or minimum output, a higher comparable fee,
 *     a worse price-impact band, or a known impact
 *     becoming unknown) is a new decision that must pass
 *     the worse-quote diff card first. A worse route is
 *     never installed silently.
 */
object RouteSelectionPolicy {

    const val MAX_ROUTES_KEPT = 5

    enum class Decision { DIRECT, REQUIRES_DIFF }

    fun rankAndCap(quotes: List<SwapQuote>): List<SwapQuote> =
        NetOfGasRanking.rank(quotes, cap = MAX_ROUTES_KEPT)

    fun decision(held: SwapQuote, candidate: SwapQuote): Decision = when {
        candidate.id == held.id -> Decision.DIRECT
        QuoteDiffPolicy.isWorse(held, candidate) -> Decision.REQUIRES_DIFF
        else -> Decision.DIRECT
    }
}
