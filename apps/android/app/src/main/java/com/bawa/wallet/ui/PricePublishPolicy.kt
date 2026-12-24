package com.bawa.wallet.ui

import com.bawa.wallet.prices.PriceService
import java.math.BigDecimal

/**
 * Price resilience (15 Dec 2026): how a price refresh
 * publishes over the rows already on screen.
 *
 * The defect this closes: updatePricesAndTotal swallowed a
 * fetch failure into an empty map and republished every row
 * with usdPrice = null — one DexScreener 429 erased the
 * cached prices the cache-first seed had just painted, the
 * hero total collapsed, and nothing anywhere said why.
 * The rule now: a refresh only ever ADDS or REPLACES
 * figures it actually read. Fresh prices win, then the
 * Room cache, then the figure already on the row; a failed
 * or partial fetch leaves every other figure standing and
 * the staleness state (not blank rows) tells the user.
 */
object PricePublishPolicy {

    /** The price-map key a row reads: (chainId, contract-or-"native"). */
    fun keyOf(row: AssetRow): Pair<Long, String> =
        if (row.contract == null) {
            row.chain.chainId to PriceService.NATIVE_KEY
        } else {
            row.chain.chainId to row.contract.lowercase()
        }

    /**
     * The merged price map a publish values rows and the
     * hero total from: [fresh] over [cached], with any
     * price already on a [previous] row filling a key
     * neither map carries (a token priced last refresh
     * whose cache row was pruned must not drop out of the
     * total on a failed refresh).
     */
    fun mergedPrices(
        cached: Map<Pair<Long, String>, BigDecimal>,
        fresh: Map<Pair<Long, String>, BigDecimal>,
        previous: List<AssetRow>,
    ): Map<Pair<Long, String>, BigDecimal> {
        // Batch 3 fault fix: a non-positive figure is not
        // a price (TinyPricePolicy) — a corrupt cache row
        // ("0"/"-5" parses fine) or corrupt fresh leg must
        // never override a good figure or publish $0.
        // Only positive prices enter the merge, at every
        // layer: fresh over cached, previous filling gaps.
        val merged = cached.filterValues { it.signum() > 0 }
            .toMutableMap()
        for ((key, price) in fresh) {
            if (price.signum() > 0) merged[key] = price
        }
        for (row in previous) {
            val price = row.usdPrice?.takeIf { it.signum() > 0 }
                ?: continue
            merged.putIfAbsent(keyOf(row), price)
        }
        return merged
    }

    /**
     * RECHECK2 RC-1: rows rebuilt from stored balances carry
     * no figures; publishing them raw blanked every price on
     * screen until the fetch landed (and defeated the
     * previous-row merge floor, which then read the blanked
     * rows). Carry the previous row's figures over the
     * rebuild so a balance emission never erases a price.
     */
    fun carryOver(
        rows: List<AssetRow>,
        previous: List<AssetRow>,
    ): List<AssetRow> = valuedRows(
        rows, emptyMap(), emptyMap(), emptyMap(), emptyMap(), previous,
    )

    /**
     * Rows valued from [prices], with change/sparkline/icon
     * layered from the fresh legs where they landed and
     * kept from the [previous] row where they did not —
     * a failed enrichment leg never strips a figure the
     * row already showed.
     */
    fun valuedRows(
        rows: List<AssetRow>,
        prices: Map<Pair<Long, String>, BigDecimal>,
        changes: Map<Pair<Long, String>, BigDecimal>,
        sparks: Map<Pair<Long, String>, List<BigDecimal>>,
        icons: Map<Pair<Long, String>, String>,
        previous: List<AssetRow>,
    ): List<AssetRow> {
        val prevByKey = previous.associateBy { keyOf(it) }
        return rows.map { row ->
            val key = keyOf(row)
            val prev = prevByKey[key]
            // Non-positive never overrides (see mergedPrices):
            // fall back to the previous good figure, else
            // honestly blank — never a $0/negative value.
            val price = prices[key]?.takeIf { it.signum() > 0 }
                ?: prev?.usdPrice?.takeIf { it.signum() > 0 }
            val usd = price?.let {
                BigDecimal(row.rawBalance)
                    .divide(BigDecimal.TEN.pow(row.decimals)).multiply(it)
            }
            row.copy(
                usdPrice = price,
                usdValue = usd,
                changeH24 = changes[key] ?: prev?.changeH24,
                sparkSeries = sparks[key] ?: prev?.sparkSeries,
                iconUrl = row.contract?.let {
                    icons[row.chain.chainId to it.lowercase()]
                } ?: prev?.iconUrl,
            )
        }
    }
}
