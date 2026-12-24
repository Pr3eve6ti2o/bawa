package com.bawa.wallet.ui

import com.bawa.wallet.tokens.TokenInfo
import java.math.BigDecimal
import java.math.BigInteger

/**
 * PR-3 aggregation for the token page, identity delegated
 * to [AssetFamily] (batch 2, minor12h item 7): the old
 * registry (symbol, name) key permanently split bridged
 * variants and WETH/ETH from their family — the opposite of
 * the unified requirement. Group membership is now the one
 * explicit family member list every surface uses; bridged
 * and wrapped members join tagged, lookalikes never do.
 *
 * AGGREGATION IS A DISPLAY TOTAL, NEVER A MERGED BALANCE.
 * [aggregate] sums each variant's own priced position
 * (chain-scoped pricing, RP2F) and each variant's own token
 * amount normalised by its own decimals. Per-chain
 * positions stay individually intact and actionable.
 */
object AssetGroupingPolicy {

    /**
     * The registry members of [entry]'s family (bridged and
     * wrapped included, tagged in AssetFamily), in registry
     * order. Empty when [entry] is not an exact family
     * member — a lookalike copying symbol and name anchors
     * nothing. Native/non-EVM members have no TokenInfo and
     * are resolved through AssetFamily directly.
     */
    fun groupFor(entry: TokenInfo, registry: List<TokenInfo>): List<TokenInfo> {
        val familyId = AssetFamily.familyIdForEvm(entry.chainId, entry.contract)
            ?: return emptyList()
        return registry.filter {
            AssetFamily.familyIdForEvm(it.chainId, it.contract) == familyId
        }
    }

    /** True when the group spans more than one network. */
    fun isGrouped(group: List<TokenInfo>): Boolean =
        group.map { it.chainId }.distinct().size >= 2

    /** One variant's real position, read on its own chain. */
    data class VariantPosition(
        val chainId: Long,
        val rawBalance: BigInteger,
        val decimals: Int,
        /** This chain's position priced on this chain (RP2F); null when unpriced. */
        val usdValue: BigDecimal?,
    )

    data class Aggregate(
        /**
         * Sum of the priced per-chain positions; null when no
         * held position is priced (and some balance is held) —
         * the caller then shows the breakdown without a total
         * rather than a partial figure dressed as complete.
         */
        val totalUsd: BigDecimal?,
        /** Exact cross-chain token amount: each chain's balance normalised by its own decimals, summed. */
        val totalAmount: BigDecimal,
        /** False when a nonzero position is unpriced — the total then counts priced holdings only, and says so. */
        val pricedComplete: Boolean,
        /** How many variants carry a nonzero balance. */
        val heldCount: Int,
    )

    fun aggregate(positions: List<VariantPosition>): Aggregate {
        var totalAmount = BigDecimal.ZERO
        var totalUsd = BigDecimal.ZERO
        var anyPriced = false
        var pricedComplete = true
        var heldCount = 0
        for (position in positions) {
            totalAmount += BigDecimal(position.rawBalance).movePointLeft(position.decimals)
            if (position.rawBalance.signum() > 0) {
                heldCount++
                if (position.usdValue == null) pricedComplete = false
            }
            position.usdValue?.let {
                totalUsd += it
                anyPriced = true
            }
        }
        return Aggregate(
            totalUsd = when {
                anyPriced -> totalUsd
                heldCount == 0 -> BigDecimal.ZERO
                else -> null
            },
            totalAmount = totalAmount,
            pricedComplete = pricedComplete,
            heldCount = heldCount,
        )
    }
}
