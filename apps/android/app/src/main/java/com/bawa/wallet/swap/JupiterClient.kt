package com.bawa.wallet.swap

import com.bawa.wallet.nonevm.NonEvmHttp
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Solana swaps via Jupiter's keyless tier (G24).
 *
 * Endpoint reality, verified live 4 Dec 2026: the legacy
 * quote-api.jup.ag/v6 host answers nothing; the keyless tier now
 * lives at lite-api.jup.ag under the /swap/v1 API and needs NO
 * API key for quote or swap-transaction building (both calls
 * were exercised without one — see branches/G24-jupiter-swaps.md).
 * If Jupiter ever gates this host behind a key, this client fails
 * honestly with its HTTP error; no key will ever be embedded.
 *
 * Jupiter builds the transaction; we sign it as-is
 * (ExternalTransactionSigner) after the same safety presentation
 * the EVM path uses: price impact and slippage are SEPARATE
 * checks, the B15/B17 impact bands apply unchanged (≥50% is a
 * hard block with no override), and the minimum received is the
 * quote's own otherAmountThreshold.
 */
class JupiterClient(private val baseUrl: String = "https://lite-api.jup.ag/swap/v1") {

    data class Quote(
        val inputMint: String,
        val outputMint: String,
        val inAmount: BigInteger,
        val outAmount: BigInteger,
        /** Minimum received at the requested slippage (otherAmountThreshold). */
        val minReceived: BigInteger,
        val slippageBps: Int,
        /** Jupiter's priceImpactPct — a PERCENT string ("0.12" = 0.12%). */
        val priceImpactPct: BigDecimal?,
        /** Route labels in order, e.g. ["Orca", "Raydium"]. */
        val routeLabels: List<String>,
        /**
         * Batch 3: structured route legs — venue, pool
         * (ammKey), in/out mints + amounts, split percent.
         * A split route (60% Orca / 40% Raydium) must never
         * render as a sequential path. Defaulted for
         * fixtures; parse always fills it when stated.
         */
        val routeSteps: List<JupiterRouteStep> = emptyList(),
        /** Jupiter's swapUsdValue (input-side USD), when stated. */
        val swapUsdValue: BigDecimal? = null,
        /** The raw quote object — Jupiter's /swap requires it back verbatim. */
        val raw: JsonObject,
    )

    data class JupiterRouteStep(
        val label: String,
        val ammKey: String?,
        val inputMint: String?,
        val outputMint: String?,
        val inAmount: BigInteger?,
        val outAmount: BigInteger?,
        /** Split share percent; 100 on a single-leg route. */
        val percent: BigDecimal?,
    )

    data class SwapTransaction(
        /** Base64 of the serialized (v0) transaction, unsigned. */
        val transactionBase64: String,
        val lastValidBlockHeight: Long,
        val prioritizationFeeLamports: Long?,
    )

    suspend fun quote(
        inputMint: String,
        outputMint: String,
        amountRaw: BigInteger,
        slippageBps: Int,
    ): Quote {
        // DEEP-FIX (DL-207): parameters go through the URL
        // builder (encoded), not raw interpolation — a mint
        // string containing & or = used to corrupt the query.
        val url = (baseUrl + "/quote").toHttpUrl().newBuilder()
            .addQueryParameter("inputMint", inputMint)
            .addQueryParameter("outputMint", outputMint)
            .addQueryParameter("amount", amountRaw.toString())
            .addQueryParameter("slippageBps", slippageBps.toString())
            .addQueryParameter("restrictIntermediateTokens", "true")
            .build().toString()
        val root = NonEvmHttp.parse(NonEvmHttp.getText(url)).jsonObject
        return parseQuote(root)
    }

    suspend fun swapTransaction(quote: Quote, userPublicKey: String): SwapTransaction {
        val body = buildJsonObject {
            put("quoteResponse", quote.raw)
            put("userPublicKey", userPublicKey)
            put("wrapAndUnwrapSol", true)
            put("dynamicComputeUnitLimit", true)
        }.toString()
        val root = NonEvmHttp.parse(NonEvmHttp.postJson("$baseUrl/swap", body)).jsonObject
        root["error"]?.jsonPrimitive?.content?.let { throw IllegalStateException("Jupiter: $it") }
        return SwapTransaction(
            transactionBase64 = root["swapTransaction"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Jupiter returned no transaction."),
            lastValidBlockHeight = root["lastValidBlockHeight"]?.jsonPrimitive?.content
                ?.toLongOrNull() ?: throw IllegalStateException("Jupiter returned no block height."),
            prioritizationFeeLamports = root["prioritizationFeeLamports"]?.jsonPrimitive?.content
                ?.toLongOrNull(),
        )
    }

    companion object {
        /** Pure parse of a /swap/v1/quote response. Fails closed on shape drift. */
        fun parseQuote(root: JsonObject): Quote {
            fun field(name: String): String = root[name]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Jupiter quote is missing $name.")
            val steps = root["routePlan"]?.jsonArray?.mapNotNull { el ->
                val step = runCatching { el.jsonObject }.getOrNull()
                    ?: return@mapNotNull null
                val info = step["swapInfo"]?.jsonObject
                    ?: return@mapNotNull null
                val label = info["label"]?.jsonPrimitive?.content
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                fun bigOf(obj: kotlinx.serialization.json.JsonObject, key: String) =
                    obj[key]?.jsonPrimitive?.content?.toBigIntegerOrNull()
                        ?.takeIf { it.signum() >= 0 }
                JupiterRouteStep(
                    label = label,
                    ammKey = info["ammKey"]?.jsonPrimitive?.content
                        ?.takeIf { it.isNotBlank() },
                    inputMint = info["inputMint"]?.jsonPrimitive?.content,
                    outputMint = info["outputMint"]?.jsonPrimitive?.content,
                    inAmount = bigOf(info, "inAmount"),
                    outAmount = bigOf(info, "outAmount"),
                    percent = step["percent"]?.jsonPrimitive?.content
                        ?.toBigDecimalOrNull()
                        ?: step["bps"]?.jsonPrimitive?.content
                            ?.toBigDecimalOrNull()
                            ?.divide(BigDecimal(100)),
                )
            } ?: emptyList()
            val route = steps.map { it.label }
            return Quote(
                inputMint = field("inputMint"),
                outputMint = field("outputMint"),
                inAmount = field("inAmount").toBigIntegerOrNull()
                    ?: throw IllegalStateException("Jupiter quote has a malformed inAmount."),
                outAmount = field("outAmount").toBigIntegerOrNull()
                    ?: throw IllegalStateException("Jupiter quote has a malformed outAmount."),
                minReceived = field("otherAmountThreshold").toBigIntegerOrNull()
                    ?: throw IllegalStateException("Jupiter quote has a malformed threshold."),
                slippageBps = field("slippageBps").toIntOrNull()
                    ?: throw IllegalStateException("Jupiter quote has a malformed slippage."),
                priceImpactPct = root["priceImpactPct"]?.jsonPrimitive?.content
                    ?.toBigDecimalOrNull(),
                routeLabels = route,
                routeSteps = steps,
                swapUsdValue = root["swapUsdValue"]?.jsonPrimitive?.content
                    ?.toBigDecimalOrNull(),
                raw = root,
            )
        }
    }
}

/** Pure safety/presentation policy over a Jupiter quote. */
object JupiterPolicy {

    /** The B15/B17 bands, reused verbatim — one impact language across both swap paths. */
    fun impactLevel(quote: JupiterClient.Quote): ImpactLevel =
        SwapService.impactLevel(quote.priceImpactPct)

    /** The B18 user ceiling applies to Jupiter quotes too. */
    fun exceedsUserCeiling(quote: JupiterClient.Quote, ceilingPct: Int): Boolean =
        SwapService.exceedsUserCeiling(quote.priceImpactPct, ceilingPct)

    /**
     * Response-integrity check (the SwapService discipline): the
     * quote must be for exactly the mints and input amount the
     * user asked for. A mismatched response is never signed.
     *
     * AUD-070: the slippage is part of the match — a response
     * carrying a different slippageBps than requested (a wider
     * tolerance quietly substituted by the API) failed every
     * other check and was signed anyway.
     */
    fun matchesRequest(
        quote: JupiterClient.Quote,
        inputMint: String,
        outputMint: String,
        amountRaw: BigInteger,
        requestedSlippageBps: Int,
    ): Boolean =
        quote.inputMint == inputMint && quote.outputMint == outputMint &&
            quote.inAmount == amountRaw && quote.slippageBps == requestedSlippageBps

    /** A swap transaction is broadcastable only while its blockhash lives. */
    fun blockhashAlive(lastValidBlockHeight: Long, currentBlockHeight: Long): Boolean =
        currentBlockHeight <= lastValidBlockHeight

    /** Default slippage for the SOL form: 0.5% (50 bps), user-adjustable per swap. */
    const val DEFAULT_SLIPPAGE_BPS = 50
}
