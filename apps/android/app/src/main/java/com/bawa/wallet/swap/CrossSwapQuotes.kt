package com.bawa.wallet.swap

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.math.BigInteger

/**
 * Mega (19 Dec 2026) — the autoroute fetch: ask every
 * source [CrossAutoroute] selects for the intent,
 * concurrently, isolate each failure (Relay 429,
 * gas.zip illiquidity, LI.FI keyless 429 — one dead
 * source never fails the fetch while another answered),
 * and rank everything together net-of-gas.
 *
 * Executable-autoroutes: same-chain LI.FI/Kyber execute,
 * Relay same-chain stays comparison (nested approvals);
 * cross-chain LI.FI + Relay + gas.zip (native) all carry
 * sealed executable plans, ranked together net-of-gas.
 * [Result.ranked] is display truth, [Result.executable]
 * the selectable SwapQuotes in ranked order.
 */
object CrossSwapQuotes {

    data class Result(
        val ranked: List<CrossQuote>,
        val executable: List<SwapQuote>,
        /** Source → failure message, for honest
         *  "source unavailable" display. Never raw
         *  upstream text beyond our own client errors. */
        val failures: Map<CrossSource, String>,
    ) {
        val best: CrossQuote? get() = CrossRanking.best(ranked)
        val bestExecutable: CrossQuote?
            get() = CrossRanking.bestExecutable(ranked)
        val quoteOnlyBeatsExecutable: Boolean
            get() = CrossRanking.quoteOnlyBeatsExecutable(ranked)
    }

    /**
     * EVM intent fetch. Same-chain: LI.FI/Kyber executable
     * + Relay comparison. Cross-chain: LI.FI admitted
     * bridges + Relay sealed deposit + gas.zip native
     * refuel, each executable only if CrossExecution
     * validates it against the request.
     */
    suspend fun evm(
        fromChainId: Long,
        toChainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        fromNetwork: String,
        toNetwork: String,
        fromSymbol: String,
        toSymbol: String,
        slippage: Double = 0.005,
        topupGas: Boolean = false,
        fromNativeUsdPrice: java.math.BigDecimal? = null,
        fromAmountUsd: java.math.BigDecimal? = null,
    ): Result = coroutineScope {
        val intent = if (fromChainId == toChainId) {
            CrossIntent.SAME_CHAIN_EVM
        } else {
            CrossIntent.CROSS_CHAIN_EVM
        }
        val nativeToNative = SwapService.isNative(fromToken) &&
            SwapService.isNative(toToken)
        val sources = CrossAutoroute.sourcesFor(intent, nativeToNative)

        val executableDeferred = if (intent == CrossIntent.SAME_CHAIN_EVM) {
            async {
                runCatching {
                    SwapRouteSources.getQuotes(
                        chainId = fromChainId,
                        fromToken = fromToken,
                        toToken = toToken,
                        fromAmount = fromAmount,
                        fromAddress = fromAddress,
                        slippage = slippage,
                    )
                }
            }
        } else {
            null
        }
        val lifiCrossDeferred = if (intent == CrossIntent.CROSS_CHAIN_EVM) {
            async {
                runCatching {
                    listOf(
                        LifiClient.getQuote(
                            fromChainId = fromChainId,
                            toChainId = toChainId,
                            fromToken = fromToken,
                            toToken = toToken,
                            fromAmount = fromAmount,
                            fromAddress = fromAddress,
                            slippage = slippage,
                            toAddress = fromAddress,
                            allowBridges = DiamondCalldata.ALLOW_BRIDGES,
                        ),
                    )
                }
            }
        } else {
            null
        }
        val relayDeferred = if (CrossSource.RELAY in sources) {
            async {
                runCatching {
                    RelayClient.getQuote(
                        RelayClient.QuoteRequest(
                            user = fromAddress,
                            originChainId = fromChainId,
                            destinationChainId = toChainId,
                            originCurrency = relayCurrency(fromToken),
                            destinationCurrency = relayCurrency(toToken),
                            amount = fromAmount,
                            recipient = fromAddress,
                            fromNetwork = fromNetwork,
                            toNetwork = toNetwork,
                            fromSymbol = fromSymbol,
                            toSymbol = toSymbol,
                            topupGas = topupGas &&
                                intent == CrossIntent.CROSS_CHAIN_EVM,
                        ),
                    )
                }
            }
        } else {
            null
        }
        val gasZipDeferred = if (CrossSource.GASZIP in sources) {
            async {
                runCatching {
                    // Price origin gas so net is known where
                    // possible: FeeOracle NORMAL max fee x
                    // a conservative deposit gas bound. Any
                    // failure leaves net honestly unknown.
                    val originGasUsd = runCatching {
                        val originChain = com.bawa.wallet.chains
                            .Chain.BUILT_INS.firstOrNull {
                                it.chainId == fromChainId
                            } ?: return@runCatching null
                        val price = fromNativeUsdPrice
                            ?: return@runCatching null
                        val fee = com.bawa.wallet.send.FeeOracle.quote(
                            com.bawa.wallet.chains.RpcClient(originChain),
                            com.bawa.wallet.send.FeeTier.NORMAL,
                        )
                        java.math.BigDecimal(fee.maxFeePerGas)
                            .multiply(java.math.BigDecimal(70_000))
                            .movePointLeft(originChain.nativeDecimals)
                            .multiply(price)
                    }.getOrNull()
                    GasZipClient.getQuote(
                        GasZipClient.QuoteRequest(
                            depositChainId = fromChainId,
                            outboundChainId = toChainId,
                            depositWei = fromAmount,
                            fromAddress = fromAddress,
                            toAddress = fromAddress,
                            fromNetwork = fromNetwork,
                            toNetwork = toNetwork,
                            fromSymbol = fromSymbol,
                            toSymbol = toSymbol,
                            originGasUsd = originGasUsd,
                            depositUsd = fromAmountUsd,
                        ),
                    )
                }
            }
        } else {
            null
        }

        val failures = LinkedHashMap<CrossSource, String>()
        fun <T> unwrap(
            result: kotlin.Result<T>?,
            source: CrossSource,
        ): T? {
            if (result == null) return null
            result.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
                failures[source] = cleanFailure(source, error)
            }
            return result.getOrNull()
        }

        val sameChainExecutable =
            unwrap(executableDeferred?.await(), CrossSource.LIFI) ?: emptyList()
        val lifiCross = unwrap(lifiCrossDeferred?.await(), CrossSource.LIFI)
            ?: emptyList()
        // Wave3: a cross quote is executable only after the
        // full request-bound validation (recipient,
        // destination, admitted tool, calldata decode).
        // A quote that fails stays visible as comparison
        // with its limitation — never silently executable.
        val crossRequest = CrossUserRequest(
            fromChainId = fromChainId,
            toChainId = toChainId,
            fromToken = fromToken,
            toToken = toToken,
            fromAmount = fromAmount,
            recipient = fromAddress,
        )
        val originChain = com.bawa.wallet.chains.Chain.BUILT_INS
            .firstOrNull { it.chainId == fromChainId }
        val crossExecutable = lifiCross.filter { candidate ->
            originChain != null && runCatching {
                CrossExecution.validate(originChain, candidate, crossRequest)
            }.isSuccess
        }
        val relayQuote = unwrap(relayDeferred?.await(), CrossSource.RELAY)
        val gasZipQuote = unwrap(gasZipDeferred?.await(), CrossSource.GASZIP)
        // Provider plans re-validated against the request
        // here too — parse binding alone never selects.
        fun providerExecutable(candidate: SwapQuote?): SwapQuote? =
            candidate?.takeIf {
                originChain != null && intent == CrossIntent.CROSS_CHAIN_EVM &&
                    runCatching {
                        CrossExecution.validate(originChain, it, crossRequest)
                    }.isSuccess
            }
        val relayExecutable = providerExecutable(relayQuote?.swapQuote)
        val gasZipExecutable = providerExecutable(gasZipQuote?.swapQuote)
        val relay = relayQuote?.cross?.let {
            if (relayExecutable != null) it else it.copy(
                executable = false,
                quoteId = null,
                limitation = it.limitation
                    ?: "Relay route can't be verified; comparison only",
            )
        }
        val gasZip = gasZipQuote?.cross?.let {
            if (gasZipExecutable != null) it else it.copy(
                executable = false,
                quoteId = null,
                limitation = it.limitation
                    ?: "gas.zip route can't be verified; comparison only",
            )
        }

        val cross = ArrayList<CrossQuote>()
        cross += sameChainExecutable.map {
            CrossQuoteAdapters.fromSwapQuote(
                it, fromNetwork, toNetwork, fromSymbol, toSymbol,
                executable = true,
            )
        }
        cross += lifiCross.map { candidate ->
            val canExecute = candidate in crossExecutable
            CrossQuoteAdapters.fromSwapQuote(
                candidate, fromNetwork, toNetwork, fromSymbol, toSymbol,
                executable = canExecute,
            ).copy(
                limitation = if (canExecute) {
                    null
                } else {
                    "This bridge route can't be verified yet; " +
                        "quote shown for comparison"
                },
            )
        }
        relay?.let { cross += it }
        gasZip?.let { cross += it }

        if (cross.isEmpty()) {
            throw IllegalStateException(
                "No route could be quoted. " +
                    failures.entries.joinToString("; ") {
                        "${it.key.displayName}: ${it.value}"
                    },
            )
        }
        val ranked = CrossRanking.rank(cross)
        val executableById = (sameChainExecutable + crossExecutable +
            listOfNotNull(relayExecutable, gasZipExecutable))
            .associateBy { it.id }
        // Selectable routes in ranked order; shortfall-
        // dropped known-net routes do not reappear, and
        // unknown-net executable routes stay selectable
        // after known-net (never auto-selected Best).
        val rankedExecutable = ranked.mapNotNull { row ->
            row.quoteId?.let { executableById[it] }
        }.distinctBy { it.id }
        val executable = if (intent == CrossIntent.SAME_CHAIN_EVM) {
            // Same-chain list keeps SwapRouteSources order
            // (already net-ranked there); Relay comparison
            // has no SwapQuote and cannot enter.
            sameChainExecutable
        } else {
            rankedExecutable
        }
        Result(
            ranked = ranked,
            executable = executable,
            failures = failures,
        )
    }

    /** User-safe failure line: no HTTP codes, hostnames
     *  or raw upstream text ever reach the UI. */
    fun cleanFailure(source: CrossSource, error: Throwable): String =
        when {
            error is RelayClient.ThrottledException ->
                "Relay is busy; other routes shown"
            else -> "${source.displayName} unavailable"
        }

    /** Relay's native sentinel is the zero address. */
    fun relayCurrency(token: String): String =
        if (SwapService.isNative(token)) {
            "0x0000000000000000000000000000000000000000"
        } else {
            token
        }
}
