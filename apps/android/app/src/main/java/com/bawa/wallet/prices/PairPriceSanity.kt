package com.bawa.wallet.prices

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * RP2-8 (audit 2026-12): cross-pair sanity for deepest-liquidity
 * price selection. Deepest-wins alone lets one broken pool set
 * the price — measured live on Linea, where USDC's deepest pair
 * reported $3.10 while twenty-plus other pairs for the same
 * token clustered at ≈ $1.0016, and the app valued the holding
 * at 3.1×. A wrong price is worse than a missing one: it flows
 * into the hero total, valuations and cost basis.
 *
 * The rule, deliberately conservative:
 *  - Fewer than three candidates: no cluster exists to judge
 *    against, so the deepest pair wins, exactly as before.
 *  - Otherwise the cluster reference is the DEPTH-WEIGHTED
 *    MEDIAN candidate price (B9D-02: an unweighted median let
 *    two dust pools — $2.22 and $0 of liquidity — outvote a
 *    pump.fun token's real $3,841 pool and price it 3.58x
 *    high; but raw liquidity weighting would hand the median
 *    to a wild pool claiming $100k against a $600 cluster —
 *    claimed depth is attacker-printable, B9D-01's lesson.
 *    So a pool's vote is log10(1 + liquidity): each 10x of
 *    depth earns one more vote, dust under the vote floor
 *    earns none. Dust cannot outvote depth, claimed depth
 *    cannot outvote a cluster, and a broken deepest pool
 *    still loses when the rest of the market clusters
 *    elsewhere — Linea USDC). A price
 *    is cluster-consistent when it sits within a factor of
 *    [MAX_RATIO] of the median in either direction.
 *  - If the deepest pair is cluster-consistent, it wins —
 *    the common case is untouched.
 *  - If it is not, the deepest cluster-consistent pair wins
 *    instead. If no candidate is consistent (two clusters, the
 *    median stranded between them), the candidate closest to
 *    the median wins — always a real pair's own price, never
 *    an averaged or invented figure.
 *
 * Pure and generic over the candidate type so both selection
 * sites (PriceService.parsePrices, MarketService.parsePairStats)
 * apply the identical rule and map back to their own records.
 */
object PairPriceSanity {

    /** One priced observation of the same token on the same chain. */
    data class Candidate(val price: BigDecimal, val liquidityUsd: BigDecimal)

    /** A price more than this factor from the cluster median is wild. */
    val MAX_RATIO: BigDecimal = BigDecimal("2")

    fun select(candidates: List<Candidate>): Candidate? =
        select(candidates, { it.price }, { it.liquidityUsd })

    fun <T> select(
        candidates: List<T>,
        price: (T) -> BigDecimal,
        liquidityUsd: (T) -> BigDecimal,
    ): T? {
        if (candidates.isEmpty()) return null
        val deepest = candidates.maxByOrNull { liquidityUsd(it) } ?: return null
        if (candidates.size < 3) return deepest
        val median = weightedMedian(candidates, price, liquidityUsd)
        if (median.signum() <= 0) return deepest
        fun consistent(p: BigDecimal): Boolean =
            p <= median.multiply(MAX_RATIO) && p.multiply(MAX_RATIO) >= median
        if (consistent(price(deepest))) return deepest
        val cluster = candidates.filter { consistent(price(it)) }
        if (cluster.isNotEmpty()) {
            return cluster.maxByOrNull { liquidityUsd(it) } ?: deepest
        }
        // No candidate agrees with the median (split clusters):
        // the closest real price to the median, by ratio distance.
        return candidates.minByOrNull { ratioDistance(price(it), median) } ?: deepest
    }

    /**
     * B9D-02: the price at which cumulative vote (ascending
     * price order) first reaches half the total vote — always
     * a real pair's own price. Vote = log10(1 + liquidity),
     * and only for pools at or above the vote floor: the
     * lesser of $100 and 1% of the deepest pool (the TAC dust
     * pools at $2.22/$0 against $3,841 earn no vote; the
     * $100-$300 cluster pools against a claimed-$100k wild
     * pool still vote, and outvote it). When no candidate
     * reports depth there is nothing to weight by, so the
     * plain median stands (pre-B9D-02 rule).
     */
    private fun <T> weightedMedian(
        candidates: List<T>,
        price: (T) -> BigDecimal,
        liquidityUsd: (T) -> BigDecimal,
    ): BigDecimal {
        val byPrice = candidates.sortedBy { price(it) }
        val depths = byPrice.map { liquidityUsd(it).max(BigDecimal.ZERO) }
        val deepest = depths.maxOrNull() ?: BigDecimal.ZERO
        if (deepest.signum() <= 0) {
            val sorted = byPrice.map { price(it) }
            return if (sorted.size % 2 == 1) {
                sorted[sorted.size / 2]
            } else {
                (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2])
                    .divide(BigDecimal(2), 12, RoundingMode.HALF_UP)
            }
        }
        val floor = BigDecimal(100).min(deepest.divide(BigDecimal(100)))
        val weights = depths.map { depth ->
            if (depth < floor) {
                0.0
            } else {
                kotlin.math.log10(1.0 + depth.toDouble())
            }
        }
        val total = weights.sum()
        var cumulative = 0.0
        for (i in byPrice.indices) {
            cumulative += weights[i]
            if (cumulative * 2.0 >= total) {
                return price(byPrice[i])
            }
        }
        return price(byPrice.last())
    }

    private fun ratioDistance(p: BigDecimal, median: BigDecimal): BigDecimal =
        if (p >= median) {
            p.divide(median, 12, RoundingMode.HALF_UP)
        } else {
            median.divide(p, 12, RoundingMode.HALF_UP)
        }
}
