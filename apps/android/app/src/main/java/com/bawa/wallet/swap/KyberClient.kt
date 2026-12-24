package com.bawa.wallet.swap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.BigInteger

/**
 * CMP-02/R8 second route source (11 Dec 2026 integration
 * batch): KyberSwap's aggregator API, keyless like LI.FI
 * (no key exists in the binary; the x-client-id header is
 * a plain identifier, not a credential). Motivation is
 * resilience as much as breadth: the keyless LI.FI tier
 * rate-limited this wallet's egress with HTTP 429 in the
 * 11 Dec probe round, and a second source behind the
 * SAME gates keeps swaps quotable when one source is
 * down. Nothing about Kyber bypasses a gate: the quote
 * it returns is a plain [SwapQuote] that must still pass
 * SwapService.validateQuote (integrity match +
 * SpenderPolicy + impact bands + native-value rule),
 * verifyCalldata, the freshness window and the review —
 * exactly as a LI.FI quote does.
 *
 * Native legs: Kyber's sentinel is the all-e address
 * [NATIVE_SENTINEL] — proven live on Base 11 Dec 2026
 * (native→USDC route + build, transactionValue ==
 * amountIn, recipient in calldata, no approve selector;
 * USDC→native route likewise). The earlier probe's
 * "tokenIn invalid" was not reproduced with this form.
 * No wrapping step is introduced: native in carries its
 * value in the transaction, native out is paid by the
 * router, and validateQuote's native-value rule checks
 * both directions. Token legs approve the router for the
 * EXACT amount through the existing approval path —
 * never unlimited.
 *
 * Enabled chains are evidence-only: [CHAIN_SLUGS] holds
 * exactly the chains where a live keyless route named
 * the router on 11 Dec 2026 (build outcome recorded per
 * chain in bugfix-ui/fragments/kyber-integration.md;
 * egress 429/transport failures are recorded, never
 * read as refusals), and
 * SpenderPolicy admits that router on exactly those
 * chains. A chain absent here is never queried.
 *
 * Fees: we request no integrator/extra fee. A response
 * carrying a non-empty extraFee is refused outright —
 * a fee this wallet did not ask for is never silently
 * absorbed into the quote. gasCostUsd is gasUsd plus
 * the L1 additional cost when the build states one
 * (summary l1FeeUsd otherwise), so NetOfGasRanking
 * subtracts the whole network cost; a missing gasUsd
 * leaves the net unknown, never zero.
 */
object KyberClient {
    private const val BASE = "https://aggregator-api.kyberswap.com"
    private const val CLIENT_ID = "bawa-wallet"

    /** KyberSwap MetaAggregationRouter — named by every
     *  evidenced route/build response. SpenderPolicy
     *  admits it per evidenced chain only. */
    const val ROUTER = "0x6131B5fae19EA4f9D964eAc0408E4408b66337b5"

    /** Kyber's native-token sentinel (all-e form). */
    const val NATIVE_SENTINEL = "0xeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"

    /** Kyber caps slippageTolerance at 2000 bps (20%)
     *  without ignoreCappedSlippage, which this wallet
     *  never sends: a wider user tolerance simply means
     *  no Kyber quote, never a silently clamped minimum. */
    const val MAX_SLIPPAGE_BPS = 2_000

    /**
     * Chain id → Kyber slug, EVIDENCED chains only
     * (live route naming the router, 11 Dec 2026 — see
     * the integration fragment for the per-chain record,
     * including build outcomes).
     */
    val CHAIN_SLUGS: Map<Long, String> = mapOf(
        8453L to "base",
        1L to "ethereum",
        10L to "optimism",
        56L to "bsc",
        130L to "unichain",
        137L to "polygon",
        146L to "sonic",
        143L to "monad",
        999L to "hyperevm",
        4663L to "robinhood",
        5042L to "arc",
        9745L to "plasma",
        42161L to "arbitrum",
        43114L to "avalanche",
        59144L to "linea",
    )

    fun supportsChain(chainId: Long): Boolean = chainId in CHAIN_SLUGS

    private val json = Json { ignoreUnknownKeys = true }
    private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

    /** Slippage fraction → Kyber bps, or null when the
     *  tolerance is outside what Kyber accepts unclamped. */
    fun slippageBps(fraction: Double): Int? {
        if (!fraction.isFinite() || fraction <= 0.0) return null
        val bps = kotlin.math.round(fraction * 10_000).toInt()
        return bps.takeIf { it in 1..MAX_SLIPPAGE_BPS }
    }

    /** The token address Kyber is asked about: native
     *  (either of the wallet's native forms) becomes the
     *  Kyber sentinel; anything else passes through. */
    fun kyberToken(token: String): String =
        if (SwapService.isNative(token)) NATIVE_SENTINEL else token

    /**
     * One executable Kyber quote: GET routes, then POST
     * route/build with the routeSummary verbatim (Kyber
     * checksums it — a rebuilt summary is rejected).
     * Throws IllegalStateException on any failure; the
     * merge layer (SwapRouteSources) treats that as
     * "this source has no quote", never as a swap error
     * when the other source answered.
     */
    suspend fun getQuote(
        chainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        slippage: Double = 0.005,
    ): SwapQuote {
        val slug = CHAIN_SLUGS[chainId]
            ?: throw IllegalStateException("KyberSwap has no evidenced route on chain $chainId")
        val bps = slippageBps(slippage)
            ?: throw IllegalStateException("Slippage $slippage is outside KyberSwap's unclamped range")
        val url = "$BASE/$slug/api/v1/routes".toHttpUrl().newBuilder()
            .addQueryParameter("tokenIn", kyberToken(fromToken))
            .addQueryParameter("tokenOut", kyberToken(toToken))
            .addQueryParameter("amountIn", fromAmount.toString())
            .build()
        val routeRoot = getJson(url.toString())
        val summary = routeSummaryOf(routeRoot)
        val buildBody = buildJsonObject {
            put("routeSummary", summary)
            put("sender", fromAddress)
            put("recipient", fromAddress)
            put("slippageTolerance", bps)
        }.toString()
        val buildRoot = postJson("$BASE/$slug/api/v1/route/build", buildBody)
        return parseQuote(
            summary = summary,
            build = dataOf(buildRoot),
            chainId = chainId,
            requestedFromToken = fromToken,
            requestedToToken = toToken,
            requestedFromAmount = fromAmount,
            slippageBps = bps,
        )
    }

    /** The routeSummary object of a routes response,
     *  verbatim — it is the build request's input. */
    fun routeSummaryOf(root: JsonObject): JsonObject =
        dataOf(root)["routeSummary"]?.jsonObject
            ?: throw IllegalStateException("KyberSwap routes response missing routeSummary")

    private fun dataOf(root: JsonObject): JsonObject {
        val code = root["code"]?.jsonPrimitive?.content
        if (code != null && code != "0") {
            val message = root["message"]?.jsonPrimitive?.content ?: "no message"
            throw IllegalStateException("KyberSwap error $code: $message")
        }
        return root["data"]?.jsonObject
            ?: throw IllegalStateException("KyberSwap response missing data")
    }

    /**
     * Pure parse of a route summary + build pair into the
     * shared [SwapQuote]. Fail-closed on every integrity
     * point the gates downstream cannot re-derive:
     * summary/build router agreement, token/amount match
     * against the request, a non-empty extraFee, and
     * non-positive outputs. The minimum received is the
     * build's amountOut under the requested slippage —
     * the figure the router enforces on-chain.
     */
    fun parseQuote(
        summary: JsonObject,
        build: JsonObject,
        chainId: Long,
        requestedFromToken: String,
        requestedToToken: String,
        requestedFromAmount: BigInteger,
        slippageBps: Int,
    ): SwapQuote {
        fun str(obj: JsonObject, key: String): String? =
            obj[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        fun big(obj: JsonObject, key: String): BigInteger? = str(obj, key)?.let {
            val parsed = try {
                BigInteger(it)
            } catch (e: NumberFormatException) {
                throw IllegalStateException("KyberSwap field $key is not an integer: $it")
            }
            if (parsed.signum() < 0) {
                throw IllegalStateException("KyberSwap field $key is negative: $it")
            }
            parsed
        }
        fun dec(obj: JsonObject, key: String): BigDecimal? =
            str(obj, key)?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }

        // A fee we never requested refuses the quote.
        val extraFee = summary["extraFee"] as? JsonObject
        val feeAmount = extraFee?.let { str(it, "feeAmount") }
        val feeReceiver = extraFee?.let { str(it, "feeReceiver") }
        if ((!feeAmount.isNullOrBlank() && feeAmount != "0") || !feeReceiver.isNullOrBlank()) {
            throw IllegalStateException(
                "KyberSwap quote carries an extra fee this wallet did not request — refused.",
            )
        }

        val summaryRouter = str(summary, "routerAddress")
            ?: throw IllegalStateException("KyberSwap summary missing routerAddress")
        val buildRouter = str(build, "routerAddress")
            ?: throw IllegalStateException("KyberSwap build missing routerAddress")
        if (!summaryRouter.equals(buildRouter, ignoreCase = true)) {
            throw IllegalStateException(
                "KyberSwap router changed between route and build — refused.",
            )
        }

        val tokenIn = str(summary, "tokenIn")
            ?: throw IllegalStateException("KyberSwap summary missing tokenIn")
        val tokenOut = str(summary, "tokenOut")
            ?: throw IllegalStateException("KyberSwap summary missing tokenOut")
        if (!tokenMatches(tokenIn, requestedFromToken) ||
            !tokenMatches(tokenOut, requestedToToken)
        ) {
            throw IllegalStateException(
                "KyberSwap route tokens $tokenIn->$tokenOut do not match the request — refused.",
            )
        }
        val amountIn = big(summary, "amountIn")
            ?: throw IllegalStateException("KyberSwap summary missing amountIn")
        if (amountIn != requestedFromAmount) {
            throw IllegalStateException(
                "KyberSwap amountIn $amountIn != requested $requestedFromAmount — refused.",
            )
        }
        val buildAmountIn = big(build, "amountIn")
        if (buildAmountIn != null && buildAmountIn != requestedFromAmount) {
            throw IllegalStateException(
                "KyberSwap build amountIn $buildAmountIn != requested $requestedFromAmount — refused.",
            )
        }
        val amountOut = big(build, "amountOut")
            ?: throw IllegalStateException("KyberSwap build missing amountOut")
        if (amountOut.signum() <= 0) {
            throw IllegalStateException("KyberSwap amountOut is not positive — refused.")
        }
        // Minimum received under the requested tolerance,
        // floored — the on-chain enforcement figure.
        val amountOutMin = amountOut
            .multiply(BigInteger.valueOf(10_000L - slippageBps))
            .divide(BigInteger.valueOf(10_000L))
        if (amountOutMin.signum() <= 0) {
            throw IllegalStateException("KyberSwap minimum received is not positive — refused.")
        }
        val txData = str(build, "data")
            ?: throw IllegalStateException("KyberSwap build missing calldata")
        val txValue = big(build, "transactionValue") ?: BigInteger.ZERO

        // Whole network cost: gas + L1 additional cost.
        // Build's additionalCostUsd and summary's l1FeeUsd
        // are the same L1 figure at two moments — take
        // the build's when stated, never both.
        val gasUsd = dec(build, "gasUsd") ?: dec(summary, "gasUsd")
        val l1Usd = dec(build, "additionalCostUsd") ?: dec(summary, "l1FeeUsd")
        val gasCostUsd = gasUsd?.let { it + (l1Usd ?: BigDecimal.ZERO) }

        return SwapQuote(
            id = "kyber-" + (str(summary, "routeID") ?: str(summary, "checksum") ?: chainId.toString()),
            tool = "kyberswap",
            fromChainId = chainId,
            toChainId = chainId,
            fromToken = tokenIn,
            toToken = tokenOut,
            fromAmount = amountIn,
            toAmount = amountOut,
            toAmountMin = amountOutMin,
            approvalAddress = buildRouter,
            txTo = buildRouter,
            txData = txData,
            txValue = txValue,
            txGasLimit = big(build, "gas") ?: big(summary, "gas"),
            fromAmountUsd = dec(build, "amountInUsd") ?: dec(summary, "amountInUsd"),
            toAmountUsd = dec(build, "amountOutUsd") ?: dec(summary, "amountOutUsd"),
            gasCostUsd = gasCostUsd,
            toolDisplayName = "KyberSwap",
            routeSteps = routeStepsOf(summary, chainId),
            feeCosts = emptyList(),
            source = SwapQuote.SOURCE_KYBER,
            l1FeeUsd = l1Usd,
        )
    }

    private fun tokenMatches(kyberToken: String, requested: String): Boolean =
        kyberToken.equals(requested, ignoreCase = true) ||
            (kyberToken.equals(NATIVE_SENTINEL, ignoreCase = true) &&
                SwapService.isNative(requested))

    /**
     * Batch 3 (minor12h item 3): every route leg preserved
     * — venue, pool, in/out token addresses, in/out
     * amounts and the leg's split share of its hop
     * (swapAmount over the hop's total input, only when
     * the hop actually splits). Live shape probed 18 Dec
     * 2026: route = hops, each hop = pool legs with
     * pool/tokenIn/tokenOut/swapAmount/amountOut/exchange.
     * Consecutive same-exchange legs are NO LONGER
     * collapsed (that silently merged split legs).
     * Absent/malformed route detail yields no steps — the
     * review then names KyberSwap alone, never an invented
     * path. Symbols stay null: Kyber states addresses, and
     * the screen resolves only the two symbols it knows.
     */
    private fun routeStepsOf(summary: JsonObject, chainId: Long): List<RouteStep> {
        val route = summary["route"] as? JsonArray ?: return emptyList()
        fun str(obj: JsonObject, key: String): String? =
            obj[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        fun big(obj: JsonObject, key: String): BigInteger? = str(obj, key)?.let {
            runCatching { BigInteger(it) }.getOrNull()?.takeIf { v -> v.signum() >= 0 }
        }
        val steps = mutableListOf<RouteStep>()
        for (hop in route) {
            val legs = (hop as? JsonArray)
                ?.mapNotNull { it as? JsonObject } ?: continue
            val hopTotalIn = legs.mapNotNull { big(it, "swapAmount") }
                .fold(BigInteger.ZERO) { a, b -> a + b }
            for (leg in legs) {
                val exchange = str(leg, "exchange") ?: continue
                val swapAmount = big(leg, "swapAmount")
                val percent = if (legs.size > 1 && swapAmount != null &&
                    hopTotalIn.signum() > 0
                ) {
                    java.math.BigDecimal(swapAmount)
                        .multiply(java.math.BigDecimal(100))
                        .divide(
                            java.math.BigDecimal(hopTotalIn), 1,
                            java.math.RoundingMode.HALF_UP,
                        )
                } else {
                    null
                }
                steps += RouteStep(
                    type = "swap",
                    toolKey = exchange,
                    toolName = exchange,
                    fromSymbol = null,
                    toSymbol = null,
                    fromChainId = chainId,
                    toChainId = chainId,
                    fromAmount = swapAmount,
                    toAmount = big(leg, "amountOut"),
                    fromTokenAddress = str(leg, "tokenIn"),
                    toTokenAddress = str(leg, "tokenOut"),
                    percent = percent,
                    poolAddress = str(leg, "pool"),
                )
            }
        }
        return steps
    }

    private suspend fun getJson(url: String): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("x-client-id", CLIENT_ID)
            .get().build()
        http.newCall(request).execute().use { response ->
            val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                response.body,
                com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
            )
                ?: throw IllegalStateException("empty KyberSwap response")
            if (!response.isSuccessful) {
                throw IllegalStateException("KyberSwap HTTP ${response.code}")
            }
            json.parseToJsonElement(text).jsonObject
        }
    }

    private suspend fun postJson(url: String, body: String): JsonObject =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url)
                .header("x-client-id", CLIENT_ID)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                )
                    ?: throw IllegalStateException("empty KyberSwap response")
                if (!response.isSuccessful) {
                    throw IllegalStateException("KyberSwap HTTP ${response.code}")
                }
                json.parseToJsonElement(text).jsonObject
            }
        }
}
