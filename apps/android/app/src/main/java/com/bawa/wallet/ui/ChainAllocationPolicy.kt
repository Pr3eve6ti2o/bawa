package com.bawa.wallet.ui

import java.math.BigDecimal

/**
 * VR-2 (visual redesign spec section 3.1): the pure math
 * behind the home hero's allocation strip and the Data-details
 * sheet's per-network breakdown. The account's holdings are
 * grouped by chain; each chain's share of the priced total
 * sizes one strip segment and one breakdown row, and the
 * largest chain is the account chip's earned ring colour.
 *
 * Real data only: the inputs are the snapshot the home screen
 * already holds — no fetch, no new data path, no invented
 * figure. A holding with no price is excluded (the
 * AllocationPolicy honesty pattern: an unpriced holding must
 * not be silently renormalised into the shares), and a priced
 * holding worth zero contributes nothing.
 *
 * S1 discipline, at the policy level: while balances are
 * hidden the result is EMPTY — no segments, no total, no
 * dominant chain — so neither the strip, the breakdown rows
 * nor the ring can leak a proportion the user chose to hide.
 * Suppression here, not at the render sites, means a future
 * consumer of this result inherits the rule.
 *
 * Deterministic by construction: segments sort by value
 * descending, ties by chainId ascending, so the same snapshot
 * always draws the same strip.
 */
object ChainAllocationPolicy {

    /** One holding as the caller knows it: [valueUsd] null = no price. */
    data class Holding(
        val chainId: Long,
        val name: String,
        val valueUsd: BigDecimal?,
    )

    /** One chain's slice: its summed priced value and its share of the total (0..1, 6 dp). */
    data class Segment(
        val chainId: Long,
        val name: String,
        val valueUsd: BigDecimal,
        val share: BigDecimal,
    )

    data class Result(
        val segments: List<Segment>,
        val totalUsd: BigDecimal,
        /** The largest chain by value — the chip ring's colour source; null when nothing is priced. */
        val dominantChainId: Long?,
    )

    private val ABSENT = Result(emptyList(), BigDecimal.ZERO, null)

    fun compute(holdings: List<Holding>, hideBalances: Boolean): Result {
        // Hidden balances suppress the whole computation: the
        // result carries nothing a renderer could leak.
        if (hideBalances) return ABSENT
        // SA-06: sums live in a non-null value type, so no
        // force-unwrap is needed to read them back.
        val byChain = LinkedHashMap<Long, Pair<String, BigDecimal>>()
        for (holding in holdings) {
            val value = holding.valueUsd ?: continue
            if (value.signum() <= 0) continue
            val existing = byChain[holding.chainId]
            byChain[holding.chainId] =
                (existing?.first ?: holding.name) to
                    ((existing?.second ?: BigDecimal.ZERO) + value)
        }
        if (byChain.isEmpty()) return ABSENT
        val total = byChain.values.fold(BigDecimal.ZERO) { acc, (_, value) -> acc + value }
        if (total.signum() <= 0) return ABSENT
        val segments = byChain.entries
            .map { (chainId, nameAndValue) ->
                Segment(
                    chainId = chainId,
                    name = nameAndValue.first,
                    valueUsd = nameAndValue.second,
                    share = shareOf(nameAndValue.second, total),
                )
            }
            .sortedWith(compareByDescending<Segment> { it.valueUsd }.thenBy { it.chainId })
        return Result(
            segments = segments,
            totalUsd = total,
            dominantChainId = segments.first().chainId,
        )
    }

    /**
     * The strip's render rule (spec section 3.1): it renders
     * only when at least two chains hold value and balances are
     * not hidden. Anything else — empty portfolio, one chain,
     * hidden — is an ABSENT strip, never an empty bar.
     */
    fun stripVisible(result: Result, hideBalances: Boolean): Boolean =
        !hideBalances && result.segments.size >= 2

    // DL-236: delegates to AllocationPolicy.shareOf — one
    // implementation of the share primitive, not two copies.
    private fun shareOf(value: BigDecimal, total: BigDecimal): BigDecimal =
        AllocationPolicy.shareOf(value, total)
}
