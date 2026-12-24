package com.bawa.wallet.swap

import java.math.BigDecimal
import java.math.BigInteger

/**
 * Mega (19 Dec 2026) — cross-swap autorouting: one
 * normalised quote shape across every swap/gas source
 * this wallet can ask keylessly, ranked on the figure
 * the user actually keeps (net of gas), with the route
 * shown properly and executability stated honestly.
 *
 * Sources and their netting rules (live-verified on the
 * VM 19 Dec 2026, quote-only; evidence in
 * connect3h/findings/cross-swap-learn.md):
 *  - LI.FI: feeCosts included=true already inside
 *    toAmount; gas paid on top. (Existing SwapQuote.)
 *  - KyberSwap: gas inside gasCostUsd; no extra fee
 *    admitted (client refuses one). (Existing.)
 *  - Jupiter (Solana): output is net of pool fees;
 *    network fee is the Solana tx fee, not in quote.
 *  - STON.fi (TON): ask_units net of pool fee
 *    (fee_percent stated); forward gas is attached TON,
 *    partly refunded — estimated consumption is the
 *    honest gas figure, never the forward amount.
 *  - Relay: currencyOut already net of relayer fee;
 *    fees.gas is origin gas on top. fees.relayer =
 *    relayerGas + relayerService — adding all three
 *    double-counts. Gas top-up bought from the input is
 *    received value and counts toward net.
 *  - gas.zip: expected native out is an estimate with
 *    NO minimum guarantee; deposit is the input, the
 *    spread is the fee. Labelled estimate, never min.
 *
 * Unknown stays unknown: a missing USD figure makes the
 * net null, never zero; unknown-net routes rank after
 * known-net and are never auto-selected best.
 */
enum class CrossSource(val displayName: String) {
    LIFI("LI.FI"),
    KYBER("KyberSwap"),
    JUPITER("Jupiter"),
    STONFI("STON.fi"),
    RELAY("Relay"),
    GASZIP("gas.zip"),
}

/** What the user is trying to do; decides which sources
 *  are even asked (autorouting), so no source is queried
 *  for a job it cannot do and no keyless quota is burnt
 *  on irrelevant quotes (Relay throttles keyless). */
enum class CrossIntent {
    SAME_CHAIN_EVM,
    CROSS_CHAIN_EVM,
    GAS_REFUEL,
    TON_SWAP,
    SOLANA_SWAP,
}

object CrossAutoroute {

    /**
     * Sources to ask for [intent], best-first ask order.
     * [nativeToNative] gates gas.zip (native gas only)
     * and Relay top-up relevance on cross-chain.
     */
    fun sourcesFor(
        intent: CrossIntent,
        nativeToNative: Boolean = false,
    ): List<CrossSource> = when (intent) {
        CrossIntent.SAME_CHAIN_EVM -> listOf(
            CrossSource.LIFI, CrossSource.KYBER, CrossSource.RELAY,
        )
        CrossIntent.CROSS_CHAIN_EVM -> buildList {
            add(CrossSource.LIFI)
            add(CrossSource.RELAY)
            if (nativeToNative) add(CrossSource.GASZIP)
        }
        CrossIntent.GAS_REFUEL -> listOf(
            CrossSource.GASZIP, CrossSource.RELAY, CrossSource.LIFI,
        )
        CrossIntent.TON_SWAP -> listOf(CrossSource.STONFI)
        CrossIntent.SOLANA_SWAP -> listOf(CrossSource.JUPITER)
    }
}

data class CrossQuote(
    val source: CrossSource,
    /** Chain ids where the family has them (EVM); null
     *  for TON/Solana, whose labels carry the network. */
    val fromChainId: Long?,
    val toChainId: Long?,
    val fromNetwork: String,
    val toNetwork: String,
    val fromSymbol: String,
    val toSymbol: String,
    val fromAmount: BigInteger,
    val toAmount: BigInteger,
    /** Router-enforced minimum, or null when the source
     *  gives only an estimate (gas.zip) — display must
     *  say estimate, never invent a minimum. */
    val toAmountMin: BigInteger?,
    val toAmountUsd: BigDecimal?,
    /** Origin gas the user pays on top, USD; null unknown. */
    val gasCostUsd: BigDecimal?,
    /** Fees paid on top of the input, USD. Null = unknown
     *  (net unknown); zero = stated none / already netted
     *  inside [toAmount]. The distinction is the
     *  double-count guard. */
    val feesOnTopUsd: BigDecimal?,
    /** Extra received value bought from the input but not
     *  in [toAmount] (Relay gas top-up), USD. */
    val extraReceivedUsd: BigDecimal? = null,
    val etaSec: Int? = null,
    /** Human route: venue/bridge names only, sanitised
     *  by the caller for remote strings. */
    val via: String,
    /** True only when this wallet can execute the quote
     *  through its existing gated pipeline today. A
     *  quote-only route may be shown for comparison but
     *  must never be auto-selected or labelled Best
     *  without its limitation beside it. */
    val executable: Boolean,
    val limitation: String? = null,
    val expiresAtMillis: Long? = null,
    /** Executable SwapQuote id this display row maps to. */
    val quoteId: String? = null,
) {
    /** USD kept: out + extra − gas − on-top fees. */
    fun netValueUsd(): BigDecimal? {
        val out = toAmountUsd ?: return null
        val gas = gasCostUsd ?: return null
        val fees = feesOnTopUsd ?: return null
        return out + (extraReceivedUsd ?: BigDecimal.ZERO) - gas - fees
    }

    /** `Base ETH → Arbitrum ETH · via Relay` grammar. */
    fun routeLine(): String {
        val path = if (fromNetwork == toNetwork) {
            "$fromNetwork $fromSymbol → $toSymbol"
        } else {
            "$fromNetwork $fromSymbol → $toNetwork $toSymbol"
        }
        return "$path · via $via"
    }
}

object CrossRanking {

    /**
     * Known-net first (net descending, ties by higher
     * minimum/expected out, then input order), routes
     * below 50% of the best known net dropped (the R9
     * shortfall rule, on net), unknown-net last in input
     * order. Executability does not reorder the list —
     * the user sees the true best price — but [best]
     * and [bestExecutable] are separate claims.
     */
    fun rank(quotes: List<CrossQuote>): List<CrossQuote> {
        if (quotes.isEmpty()) return quotes
        val indexed = quotes.withIndex().toList()
        val known = indexed.mapNotNull { entry ->
            entry.value.netValueUsd()?.let { entry to it }
        }
        val unknown = indexed.filter { it.value.netValueUsd() == null }
        val sortedKnown = known.sortedWith(
            compareByDescending<Pair<IndexedValue<CrossQuote>, BigDecimal>> { it.second }
                .thenByDescending {
                    it.first.value.toAmountMin ?: it.first.value.toAmount
                }
                .thenBy { it.first.index },
        )
        val bestNet = sortedKnown.firstOrNull()?.second
        val kept = if (bestNet != null && bestNet.signum() > 0) {
            val floorTimes = bestNet.multiply(
                BigDecimal(10_000 - SwapService.MAX_SHORTFALL_BPS),
            )
            sortedKnown.filter { (_, net) ->
                net.multiply(BigDecimal(10_000)) >= floorTimes
            }
        } else {
            sortedKnown
        }
        return kept.map { it.first.value } + unknown.map { it.value }
    }

    /** Highest known net, executable or not. */
    fun best(quotes: List<CrossQuote>): CrossQuote? =
        rank(quotes).firstOrNull { it.netValueUsd() != null }

    /** The route auto-selection may pick: highest known
     *  net among executable quotes only. */
    fun bestExecutable(quotes: List<CrossQuote>): CrossQuote? =
        rank(quotes).firstOrNull {
            it.executable && it.netValueUsd() != null
        }

    /** True when a quote-only route beats every
     *  executable one — the UI must say so plainly
     *  instead of silently offering the worse price. */
    fun quoteOnlyBeatsExecutable(quotes: List<CrossQuote>): Boolean {
        val best = best(quotes) ?: return false
        if (best.executable) return false
        val executable = bestExecutable(quotes) ?: return true
        val bestNet = best.netValueUsd() ?: return false
        val execNet = executable.netValueUsd() ?: return true
        return bestNet > execNet
    }
}

/** Adapters from the existing executable quote shapes. */
object CrossQuoteAdapters {

    fun fromSwapQuote(
        quote: SwapQuote,
        fromNetwork: String,
        toNetwork: String,
        fromSymbol: String,
        toSymbol: String,
        executable: Boolean = true,
    ): CrossQuote {
        val source = when (quote.source) {
            SwapQuote.SOURCE_KYBER -> CrossSource.KYBER
            SwapQuote.SOURCE_RELAY -> CrossSource.RELAY
            SwapQuote.SOURCE_GASZIP -> CrossSource.GASZIP
            else -> CrossSource.LIFI
        }
        // On-top fees: unknown if any on-top fee lacks a
        // USD value (NetOfGasRanking's DL-202 rule).
        val feesOnTop = if (
            quote.feeCosts.any { !it.included && it.amountUsd == null }
        ) {
            null
        } else {
            quote.feesOnTopUsd()
        }
        return CrossQuote(
            source = source,
            fromChainId = quote.fromChainId,
            toChainId = quote.toChainId,
            fromNetwork = fromNetwork,
            toNetwork = toNetwork,
            fromSymbol = fromSymbol,
            toSymbol = toSymbol,
            fromAmount = quote.fromAmount,
            toAmount = quote.toAmount,
            // gas.zip estimate is never a minimum.
            toAmountMin = if (quote.estimateOnly) null else quote.toAmountMin,
            toAmountUsd = quote.toAmountUsd,
            gasCostUsd = quote.gasCostUsd,
            feesOnTopUsd = feesOnTop,
            extraReceivedUsd = quote.extraReceivedUsd,
            etaSec = quote.executionDurationSec,
            via = RouteDisplayPolicy.viaLine(quote.routeSteps)
                ?: quote.toolDisplayName.ifEmpty { source.displayName },
            executable = executable,
            limitation = if (quote.estimateOnly) {
                "Estimated delivery, no minimum guaranteed"
            } else {
                null
            },
            expiresAtMillis = quote.expiresAtMillis,
            quoteId = quote.id,
        )
    }

    fun fromJupiter(
        quote: JupiterClient.Quote,
        fromSymbol: String,
        toSymbol: String,
        toAmountUsd: BigDecimal?,
        gasCostUsd: BigDecimal?,
    ): CrossQuote = CrossQuote(
        source = CrossSource.JUPITER,
        fromChainId = null,
        toChainId = null,
        fromNetwork = "Solana",
        toNetwork = "Solana",
        fromSymbol = fromSymbol,
        toSymbol = toSymbol,
        fromAmount = quote.inAmount,
        toAmount = quote.outAmount,
        toAmountMin = quote.minReceived,
        toAmountUsd = toAmountUsd,
        gasCostUsd = gasCostUsd,
        // Pool fees already inside outAmount.
        feesOnTopUsd = BigDecimal.ZERO,
        via = RouteDisplayPolicy.jupiterViaLine(quote.routeSteps)
            ?: CrossSource.JUPITER.displayName,
        executable = true,
    )
}
