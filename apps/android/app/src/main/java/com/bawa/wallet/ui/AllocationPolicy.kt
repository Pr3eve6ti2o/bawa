package com.bawa.wallet.ui

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * VU3 (the wave-3 U19 item): the pure math behind the home
 * allocation donut. The view is built ONLY from the user's own
 * priced holdings — the values the portfolio already computed
 * from sourced prices. A holding with no price is excluded from
 * the slices and counted, so the view can state the exclusion
 * instead of silently renormalising over a partial portfolio
 * (the G3 data-details honesty pattern). A priced holding worth
 * zero contributes nothing and is not "unpriced" — it has a
 * price; it just holds no value.
 *
 * Deterministic by construction: slices sort by value
 * descending, ties by label, so the same holdings always draw
 * the same donut and take the same palette slots.
 */
object AllocationPolicy {

    /** Real (non-Other) slices the donut shows at most. */
    const val MAX_SLICES = 7

    /** Shares below this fraction (1%) group into Other. */
    val MIN_SHARE: BigDecimal = BigDecimal("0.01")

    /** One holding as the caller knows it: [valueUsd] null = no price. */
    data class Holding(
        val id: String,
        val label: String,
        val valueUsd: BigDecimal?,
    )

    /**
     * One drawn slice. [share] is the fraction of the priced
     * total (0..1, 6 dp). [colorIndex] is the palette slot —
     * the slice's rank among the real slices; Other is −1.
     * [memberCount] is 1 for a real slice, the grouped count
     * for Other.
     */
    data class Slice(
        val label: String,
        val valueUsd: BigDecimal,
        val share: BigDecimal,
        val isOther: Boolean,
        val memberCount: Int,
        val colorIndex: Int,
    )

    data class Result(
        val slices: List<Slice>,
        val pricedTotalUsd: BigDecimal,
        val unpricedCount: Int,
    )

    fun compute(holdings: List<Holding>): Result {
        val unpricedCount = holdings.count { it.valueUsd == null }
        // SA-06: carry the checked value beside the holding
        // instead of force-unwrapping it at every use.
        val priced = holdings.mapNotNull { holding ->
            holding.valueUsd?.takeIf { it.signum() > 0 }?.let { holding to it }
        }
        val total = priced.fold(BigDecimal.ZERO) { acc, (_, value) -> acc + value }
        if (total.signum() <= 0) return Result(emptyList(), BigDecimal.ZERO, unpricedCount)
        val sorted = priced.sortedWith(
            compareByDescending<Pair<Holding, BigDecimal>> { it.second }
                .thenBy { it.first.label }.thenBy { it.first.id },
        )
        val head = mutableListOf<Pair<Holding, BigDecimal>>()
        val tail = mutableListOf<Pair<Holding, BigDecimal>>()
        for ((index, entry) in sorted.withIndex()) {
            val share = shareOf(entry.second, total)
            // The largest holding always keeps its own slice —
            // with many tiny holdings every share could fall
            // under MIN_SHARE, and an all-Other donut would say
            // nothing at all.
            if (index == 0 || (index < MAX_SLICES && share >= MIN_SHARE)) {
                head += entry
            } else {
                tail += entry
            }
        }
        val slices = head.mapIndexed { index, (holding, value) ->
            Slice(
                label = BatchGPolicy.dedupeLabel(holding.label),
                valueUsd = value,
                share = shareOf(value, total),
                isOther = false,
                memberCount = 1,
                colorIndex = index,
            )
        }.toMutableList()
        if (tail.isNotEmpty()) {
            val otherValue = tail.fold(BigDecimal.ZERO) { acc, (_, value) -> acc + value }
            slices += Slice(
                label = "Other",
                valueUsd = otherValue,
                share = shareOf(otherValue, total),
                isOther = true,
                memberCount = tail.size,
                colorIndex = -1,
            )
        }
        return Result(slices, total, unpricedCount)
    }

    // DL-236: internal (not private) so ChainAllocationPolicy
    // delegates here instead of keeping a second copy.
    internal fun shareOf(value: BigDecimal, total: BigDecimal): BigDecimal =
        value.divide(total, 6, RoundingMode.HALF_UP)

    /**
     * The legend's percent text: one decimal place. A real
     * (positive) share that rounds to 0.0 reads "<0.1%" rather
     * than claiming zero — the formatSharePercent honesty rule.
     */
    fun sharePercentText(share: BigDecimal): String {
        val pct = share.movePointRight(2).setScale(1, RoundingMode.HALF_UP)
        return if (share.signum() > 0 && pct.signum() == 0) "<0.1%" else "$pct%"
    }
}
