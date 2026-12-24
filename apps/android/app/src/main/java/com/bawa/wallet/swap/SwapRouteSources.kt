package com.bawa.wallet.swap

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.math.BigInteger

/**
 * CMP-02/R8 (11 Dec 2026 integration batch) — the merged
 * route fetch: LI.FI's multi-route surface and KyberSwap
 * (evidenced chains only) asked concurrently, merged,
 * and ranked net-of-gas ([RouteSelectionPolicy.rankAndCap]
 * → [NetOfGasRanking]).
 *
 * Failure discipline is the point of the second source:
 *  - One source failing (LI.FI's keyless 429, a Kyber
 *    timeout, a refused extra fee) never fails the fetch
 *    while the other answered — the survivor's routes are
 *    the offer, still gated per-route by the review.
 *  - Both failing rethrows the LI.FI failure (the
 *    primary source's wording is the shipped error
 *    surface); the Kyber failure is attached as
 *    suppressed, never silently swallowed.
 *  - A chain Kyber has no evidence for is never queried
 *    there (KyberClient.CHAIN_SLUGS); the fetch is then
 *    exactly the shipped LI.FI path.
 *
 * Quote expiry is unchanged and source-blind: the held
 * quote lives under QuoteFreshness's 30 s window and the
 * auto re-quote refetches through here, so a Kyber
 * routeSummary is never built or signed stale — the
 * build happens inside the fetch, inside the window.
 */
object SwapRouteSources {

    /**
     * The merge rule, pure for tests: survivors of both
     * sources ranked together; a single survivor passes
     * through ranked; no survivor rethrows [lifiFailure]
     * (with [kyberFailure] suppressed onto it) or, when
     * LI.FI was never the failure, the Kyber failure.
     */
    fun merge(
        lifi: Result<List<SwapQuote>>,
        kyber: Result<List<SwapQuote>>?,
    ): List<SwapQuote> {
        // Cancellation is not a source failure (DL-036):
        // a cancelled fetch must not return the other
        // source's quotes as if nothing happened.
        lifi.exceptionOrNull()?.let {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }
        kyber?.exceptionOrNull()?.let {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }
        val quotes = lifi.getOrDefault(emptyList()) +
            (kyber?.getOrDefault(emptyList()) ?: emptyList())
        if (quotes.isNotEmpty()) return RouteSelectionPolicy.rankAndCap(quotes)
        val lifiFailure = lifi.exceptionOrNull()
        val kyberFailure = kyber?.exceptionOrNull()
        when {
            lifiFailure != null -> {
                if (kyberFailure != null && kyberFailure !== lifiFailure) {
                    lifiFailure.addSuppressed(kyberFailure)
                }
                throw lifiFailure
            }
            kyberFailure != null -> throw kyberFailure
            else -> throw IllegalStateException("No route could be quoted.")
        }
    }

    suspend fun getQuotes(
        chainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        slippage: Double = 0.005,
    ): List<SwapQuote> = coroutineScope {
        val lifiDeferred = async {
            runCatching {
                LifiClient.getQuotes(
                    fromChainId = chainId,
                    toChainId = chainId,
                    fromToken = fromToken,
                    toToken = toToken,
                    fromAmount = fromAmount,
                    fromAddress = fromAddress,
                    slippage = slippage,
                )
            }
        }
        val kyberDeferred = if (KyberClient.supportsChain(chainId)) {
            async {
                runCatching {
                    listOf(
                        KyberClient.getQuote(
                            chainId = chainId,
                            fromToken = fromToken,
                            toToken = toToken,
                            fromAmount = fromAmount,
                            fromAddress = fromAddress,
                            slippage = slippage,
                        ),
                    )
                }
            }
        } else {
            null
        }
        merge(lifiDeferred.await(), kyberDeferred?.await())
    }
}
