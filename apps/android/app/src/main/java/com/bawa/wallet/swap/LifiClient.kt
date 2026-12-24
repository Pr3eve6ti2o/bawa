package com.bawa.wallet.swap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigInteger

/**
 * One executed leg of a quote's route (B18, from
 * `includedSteps[]`; batch 3 minor12h extends it with the
 * hop's own amounts/tokens/pool/split share so the review
 * can show WHERE the swap routes, not just the aggregator).
 * Display-only fields, all defaulted: no gate reads them.
 * [type] "protocol" legs are fee collection, never trading
 * hops — RouteDisplayPolicy keeps them out of the path.
 */
data class RouteStep(
    val type: String,
    val toolKey: String,
    val toolName: String,
    val fromSymbol: String?,
    val toSymbol: String?,
    val fromChainId: Long?,
    val toChainId: Long?,
    val fromAmount: BigInteger? = null,
    val toAmount: BigInteger? = null,
    val fromDecimals: Int? = null,
    val toDecimals: Int? = null,
    val fromTokenAddress: String? = null,
    val toTokenAddress: String? = null,
    /** Split share of this leg within its hop, percent. */
    val percent: java.math.BigDecimal? = null,
    /** Pool/AMM address when the source states it. */
    val poolAddress: String? = null,
)

/** One `estimate.gasCosts[]` entry (batch 3): SEND vs
 *  APPROVE separated, native amount beside USD. */
data class GasCost(
    val type: String,
    val amount: BigInteger?,
    val tokenSymbol: String?,
    val tokenDecimals: Int?,
    val amountUsd: java.math.BigDecimal?,
)

/**
 * One entry of the quote's top-level `estimate.feeCosts[]` (B18).
 * Netting rule (LI.FI's own gas/fee guide): [included] = true means
 * the fee is already inside the quoted toAmount — display it, never
 * add it to the user's cost again. Only the TOP-LEVEL array is read;
 * it is already the concatenation of every step's fee costs, so
 * summing step-level arrays too would double-count.
 */
data class FeeCost(
    val name: String,
    val tokenSymbol: String?,
    val amount: BigInteger?,
    /** Null when LI.FI omitted the fee token's decimals
     *  (DL-201: 18 used to be invented, mis-denominating the
     *  displayed fee amount for e.g. a 6-decimal token). */
    val tokenDecimals: Int?,
    val amountUsd: java.math.BigDecimal?,
    val percentage: java.math.BigDecimal?,
    val included: Boolean,
    /**
     * BUGFIX B1 (WB-22): LI.FI's own split of this fee
     * (feeCosts[].feeSplit) — how much of it is the
     * integrator's cut vs LI.FI's. Null when the quote
     * carries no feeSplit: unknown, never assumed zero.
     * This wallet sends no integrator parameter and takes
     * no cut; the recorded fixture's integratorFee is "0".
     */
    val integratorFeeAmount: BigInteger? = null,
    val lifiFeeAmount: BigInteger? = null,
    /** LI.FI's own fee description, when stated. */
    val description: String? = null,
)

/** A parsed LI.FI quote: everything the review screen and executor need. */
data class SwapQuote(
    val id: String,
    val tool: String,
    val fromChainId: Long,
    val toChainId: Long,
    val fromToken: String,
    val toToken: String,
    val fromAmount: BigInteger,
    val toAmount: BigInteger,
    val toAmountMin: BigInteger,
    val approvalAddress: String?,
    /** The transaction LI.FI asks us to sign. */
    val txTo: String,
    val txData: String,
    val txValue: BigInteger,
    val txGasLimit: BigInteger?,
    // DL-199: the raw quote JsonObject field was removed —
    // it was stored on every held quote and read nowhere
    // (contrast JupiterClient.Quote.raw, which is sent back
    // to Jupiter's /swap and is genuinely required there).
    /** USD values from the quote estimate (B15: price impact + net-of-gas display). */
    val fromAmountUsd: java.math.BigDecimal? = null,
    val toAmountUsd: java.math.BigDecimal? = null,
    val gasCostUsd: java.math.BigDecimal? = null,
    /** B18: human route name (toolDetails.name), the executed legs, and LI.FI's own fee lines. */
    val toolDisplayName: String = "",
    val routeSteps: List<RouteStep> = emptyList(),
    val feeCosts: List<FeeCost> = emptyList(),
    /**
     * Which aggregator produced this quote: [SOURCE_LIFI]
     * (default — every LI.FI parse) or [SOURCE_KYBER]
     * (KyberClient). The review names it, the executor's
     * LI.FI status polling runs only for LI.FI quotes, and
     * no gate reads it as permission: target/spender still
     * pass SpenderPolicy per chain either way.
     */
    val source: String = SOURCE_LIFI,
    /** Batch 3 display breakdown: per-type gas entries,
     *  LI.FI execution estimate, Kyber L1 fee (already
     *  inside [gasCostUsd] — shown as "incl.", never added). */
    val gasCosts: List<GasCost> = emptyList(),
    val executionDurationSec: Int? = null,
    val l1FeeUsd: java.math.BigDecimal? = null,
    /** Wave3: action.fromAddress / action.toAddress as the
     *  source stated them. Cross-chain execution requires
     *  recipient == owner (CrossExecution); same-chain
     *  quotes may leave them null (Kyber/Relay parses). */
    val fromAddress: String? = null,
    val recipient: String? = null,
    /** Executable-autoroutes: true only for gas.zip, whose
     *  expected output carries NO minimum guarantee.
     *  [toAmountMin] then equals [toAmount] as an internal
     *  coherence placeholder and must NEVER be displayed
     *  as a minimum — every surface checks this flag and
     *  says estimate / no minimum, behind an explicit
     *  acknowledgement gate. */
    val estimateOnly: Boolean = false,
    /** Provider tracking reference: Relay requestId,
     *  gas.zip destination short id. Null for LI.FI/Kyber. */
    val providerRef: String? = null,
    /** Relay protocol orderId bound into deposit calldata. */
    val orderId: String? = null,
    /** Extra received value bought from input (Relay gas
     *  top-up), USD — counts toward net, never double. */
    val extraReceivedUsd: java.math.BigDecimal? = null,
    val expiresAtMillis: Long? = null,
    /** Relay orderData JSON retained so the executor can
     *  re-bind destination terms at signing time, not
     *  only at parse time. Null for other sources. */
    val providerTerms: String? = null,
) {
    companion object {
        const val SOURCE_LIFI = "lifi"
        const val SOURCE_KYBER = "kyberswap"
        // Mega: Relay (RelayClient) — same review/executor
        // gates, SpenderPolicy per-chain evidence only.
        const val SOURCE_RELAY = "relay"
        const val SOURCE_GASZIP = "gaszip"
    }
    /**
     * USD total of the fees the user pays ON TOP of the swap amount —
     * only feeCosts with included = false. Included fees are already
     * netted in toAmount and must never be added (LI.FI's documented
     * double-count trap).
     */
    fun feesOnTopUsd(): java.math.BigDecimal =
        feeCosts.filter { !it.included }
            .mapNotNull { it.amountUsd }
            .fold(java.math.BigDecimal.ZERO) { a, b -> a + b }
}

/**
 * BUGFIX B1 (WB-22): the explicit integrator-fee disclosure.
 * Every LI.FI quote review states it in one line — the
 * amount when LI.FI reports a cut, "none" only when the
 * quote's own feeSplit says zero (or reports no fees at
 * all), and "not stated" when feeSplit is absent, because
 * absent evidence is not evidence of none.
 */
object IntegratorFeePolicy {

    sealed interface Disclosure {
        /** LI.FI reports an integrator cut in [fees]. */
        data class Charged(val fees: List<FeeCost>) : Disclosure

        /** The quote itself says the integrator cut is zero. */
        data object None : Disclosure

        /** Fees exist but carry no feeSplit — unknown. */
        data object NotStated : Disclosure
    }

    fun disclosure(feeCosts: List<FeeCost>): Disclosure {
        val charged = feeCosts.filter {
            (it.integratorFeeAmount?.signum() ?: 0) > 0
        }
        if (charged.isNotEmpty()) return Disclosure.Charged(charged)
        if (feeCosts.isEmpty()) return Disclosure.None
        return if (feeCosts.all { it.integratorFeeAmount != null }) {
            Disclosure.None
        } else {
            Disclosure.NotStated
        }
    }

    /**
     * The one disclosure line. [formatAmount] renders a fee
     * cost's integrator amount in its token (the screen's
     * formatter); it is only called for charged fees.
     */
    fun line(
        feeCosts: List<FeeCost>,
        formatAmount: (FeeCost) -> String?,
    ): String = when (val d = disclosure(feeCosts)) {
        is Disclosure.Charged -> d.fees.joinToString("; ") { fc ->
            val amount = formatAmount(fc)
            val netting = if (fc.included) "included in the quote" else "paid on top of the amount"
            if (amount != null) {
                "Integrator fee: $amount · $netting"
            } else {
                "Integrator fee: charged in this quote · $netting"
            }
        }
        Disclosure.None ->
            "Integrator fee: none — this wallet adds no fee to the swap."
        Disclosure.NotStated ->
            "Integrator fee: not stated in this quote."
    }
}

/**
 * LI.FI quote/status API (https://li.quest/v1) — keyless, as chosen in the
 * SPEC (no secret can be embedded in an APK, so key-requiring aggregators
 * were rejected). Parsing is defensive: any missing field fails the quote.
 */
object LifiClient {
    private const val BASE = "https://li.quest/v1"
    private val json = Json { ignoreUnknownKeys = true }
    private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

    /** B5 (R8): at most this many route steps are turned into
     *  executable quotes per fetch — LI.FI returned 5–7 routes
     *  for every pair probed live (10 Dec 2026). */
    const val MAX_STEP_FETCHES = 8

    /**
     * B5 (R8/R9) — the multi-route fetch. LI.FI's advanced
     * routes endpoint (keyless, probed live from the VM
     * 10 Dec 2026: 5–7 single-step routes per same-chain
     * pair, across the paraswap / 1inch / kyberswap / okx /
     * bitget / fly / nordstern tools) returns candidate
     * routes; each single-step route is turned into an
     * executable quote through /advanced/stepTransaction,
     * whose response has exactly the [parseQuote] shape.
     * Every probed stepTransaction targeted and approved
     * the LI.FI Diamond already in SpenderPolicy (Linea:
     * its own Diamond, also already in policy) — breadth
     * with zero new spenders.
     *
     * Failure discipline: a per-route stepTransaction
     * failure (HTTP 422 observed live for one tool/pair)
     * drops only that route. If the routes surface yields
     * fewer than two executable quotes at any point, the
     * caller gets today's single-quote path ([getQuote])
     * instead — the shipped behaviour, unchanged.
     *
     * The survivors are ranked net-of-gas
     * ([NetOfGasRanking] via
     * [RouteSelectionPolicy.rankAndCap], wired 11 Dec
     * 2026): output USD minus gas and on-top fees, the
     * R9 50% shortfall rule on the net figure, and
     * unknown-net routes kept after every known net,
     * labelled as such by the review.
     */
    suspend fun getQuotes(
        fromChainId: Long,
        toChainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        slippage: Double = 0.005,
    ): List<SwapQuote> {
        val ranked = runCatching {
            fetchRankedRoutes(fromChainId, toChainId, fromToken, toToken, fromAmount, fromAddress, slippage)
        }.getOrDefault(emptyList())
        if (ranked.size >= 2) return ranked
        return listOf(
            getQuote(fromChainId, toChainId, fromToken, toToken, fromAmount, fromAddress, slippage),
        )
    }

    private suspend fun fetchRankedRoutes(
        fromChainId: Long,
        toChainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        slippage: Double,
    ): List<SwapQuote> {
        val root = postJson(
            "$BASE/advanced/routes",
            routesRequestJson(fromChainId, toChainId, fromToken, toToken, fromAmount, fromAddress, slippage),
        )
        val steps = parseRoutes(root).take(MAX_STEP_FETCHES)
        if (steps.size < 2) return emptyList()
        val quotes = coroutineScope {
            steps.map { step ->
                async {
                    runCatching {
                        parseQuote(postJson("$BASE/advanced/stepTransaction", step.toString()))
                    }.getOrNull()
                }
            }.awaitAll()
        }.filterNotNull()
        if (quotes.size < 2) return emptyList()
        return RouteSelectionPolicy.rankAndCap(quotes)
    }

    /**
     * The /advanced/routes request body. Cross-chain routes
     * are refused at the source (allowSwitchChain = false):
     * this wallet's swap executor is same-chain only, and
     * [parseRoutes] independently keeps only same-chain
     * single-step routes.
     */
    fun routesRequestJson(
        fromChainId: Long,
        toChainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        slippage: Double,
    ): String = buildJsonObject {
        put("fromChainId", fromChainId)
        put("toChainId", toChainId)
        put("fromTokenAddress", fromToken)
        put("toTokenAddress", toToken)
        put("fromAmount", fromAmount.toString())
        put("fromAddress", fromAddress)
        put(
            "options",
            buildJsonObject {
                put("slippage", slippage)
                put("allowSwitchChain", false)
            },
        )
    }.toString()

    /**
     * The executable candidates in a routes response: the
     * step objects (stepTransaction request bodies) of the
     * routes this wallet could actually sign — single-step,
     * no chain switch, and the step's own action same-chain.
     * Anything malformed is dropped, never thrown: a routes
     * response we cannot use simply yields the single-quote
     * fallback in [getQuotes].
     */
    fun parseRoutes(root: JsonObject): List<JsonObject> {
        val routes = root["routes"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return routes.mapNotNull { el ->
            val route = el as? JsonObject ?: return@mapNotNull null
            if (route["containsSwitchChain"]?.jsonPrimitive?.booleanOrNull == true) {
                return@mapNotNull null
            }
            val steps = route["steps"] as? kotlinx.serialization.json.JsonArray
                ?: return@mapNotNull null
            if (steps.size != 1) return@mapNotNull null
            val step = steps[0] as? JsonObject ?: return@mapNotNull null
            val action = step["action"]?.jsonObject ?: return@mapNotNull null
            val fromChain = action["fromChainId"]?.jsonPrimitive?.content?.toLongOrNull()
            val toChain = action["toChainId"]?.jsonPrimitive?.content?.toLongOrNull()
            if (fromChain == null || toChain == null || fromChain != toChain) {
                return@mapNotNull null
            }
            step
        }
    }

    suspend fun getQuote(
        fromChainId: Long,
        toChainId: Long,
        fromToken: String,
        toToken: String,
        fromAmount: BigInteger,
        fromAddress: String,
        slippage: Double = 0.005,
        denyExchanges: String? = null,
        // Wave3 cross-chain: explicit recipient (always the
        // owner) + admitted-bridges restriction. Destination
        // call / gas top-up are never requested.
        toAddress: String? = null,
        allowBridges: String? = null,
    ): SwapQuote {
        val url = "$BASE/quote".toHttpUrl().newBuilder()
            .addQueryParameter("fromChain", fromChainId.toString())
            .addQueryParameter("toChain", toChainId.toString())
            .addQueryParameter("fromToken", fromToken)
            .addQueryParameter("toToken", toToken)
            .addQueryParameter("fromAmount", fromAmount.toString())
            .addQueryParameter("fromAddress", fromAddress)
            .addQueryParameter("slippage", slippage.toString())
            .apply {
                if (denyExchanges != null) addQueryParameter("denyExchanges", denyExchanges)
                if (toAddress != null) addQueryParameter("toAddress", toAddress)
                if (allowBridges != null) addQueryParameter("allowBridges", allowBridges)
            }
            .build()
        val root = getJson(url.toString())
        return parseQuote(root)
    }

    fun parseQuote(root: JsonObject): SwapQuote {
        val action = root["action"]?.jsonObject ?: throw IllegalStateException("quote missing action")
        val estimate = root["estimate"]?.jsonObject ?: throw IllegalStateException("quote missing estimate")
        val tx = root["transactionRequest"]?.jsonObject
            ?: throw IllegalStateException("quote missing transactionRequest")

        fun str(obj: JsonObject, key: String): String? = obj[key]?.jsonPrimitive?.content
        fun big(obj: JsonObject, key: String): BigInteger? = str(obj, key)?.let {
            // DEEP-FIX (DL-200): a malformed number ("0x" with
            // no digits, an uppercase 0X prefix, a decimal
            // point) used to escape as a raw
            // NumberFormatException, breaking this parser's
            // stated contract that a bad field fails the quote
            // with IllegalStateException.
            val parsed = try {
                if (it.startsWith("0x")) BigInteger(it.removePrefix("0x"), 16) else BigInteger(it)
            } catch (e: NumberFormatException) {
                throw IllegalStateException("quote field $key is not an integer: $it")
            }
            // JOB5-2F (swap F3): amounts, values and limits in
            // a quote are unsigned quantities — a negative
            // integer from the API is a malformed response and
            // fails the quote here, at parse, instead of
            // flowing into the quote the review renders.
            if (parsed.signum() < 0) throw IllegalStateException("quote field $key is negative: $it")
            parsed
        }
        fun dec(obj: JsonObject, key: String): java.math.BigDecimal? =
            str(obj, key)?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
        // DEEP-FIX (DL-202): a partially malformed gasCosts
        // array used to drop the bad entry and present the
        // survivors' sum as the total — understating the gas
        // figure the review and the quote-diff compare. Any
        // entry that cannot be read makes the total UNKNOWN
        // (null), the AUD-067 rule for the whole array.
        val gasEntries = (estimate["gasCosts"] as? kotlinx.serialization.json.JsonArray)
            ?.map { (it as? JsonObject)?.let { g -> dec(g, "amountUSD") } }
        val gasCostTotal = gasEntries
            ?.takeIf { entries -> entries.all { it != null } }
            ?.filterNotNull()
            // AUD-067: no contributing entry means the fee is
            // UNKNOWN (null), never $0.00 — the bare fold used
            // to turn an absent/empty gasCosts into ZERO, and
            // the quote-diff policy then compared re-quotes
            // against a fee that was never actually known.
            ?.takeIf { it.isNotEmpty() }
            ?.fold(java.math.BigDecimal.ZERO) { a, b -> a + b }
        val fromTokenObj = action["fromToken"]?.jsonObject ?: throw IllegalStateException("quote missing fromToken")
        val toTokenObj = action["toToken"]?.jsonObject ?: throw IllegalStateException("quote missing toToken")

        // B18 route path: walk includedSteps, expanding composite
        // steps (a step with its own includedSteps is a container —
        // its children are the executed legs). toolDetails.name is
        // the human actor name; never build on estimate.data.
        fun parseStep(step: JsonObject): RouteStep {
            val details = step["toolDetails"]?.jsonObject
            val sAction = step["action"]?.jsonObject
            val sEstimate = step["estimate"]?.jsonObject
            val fromTok = sAction?.get("fromToken")?.jsonObject
            val toTok = sAction?.get("toToken")?.jsonObject
            fun decimals(tok: JsonObject?): Int? = tok?.let { str(it, "decimals") }
                ?.toIntOrNull()?.takeIf { it in 0..36 }
            // Display amounts are read defensively: a malformed
            // hop amount omits the hop figure, it never fails
            // (or worse, alters) the executable quote.
            fun displayBig(obj: JsonObject?, key: String): BigInteger? =
                obj?.let { runCatching { big(it, key) }.getOrNull() }
            return RouteStep(
                type = str(step, "type") ?: "",
                toolKey = str(step, "tool") ?: "",
                toolName = (details?.let { str(it, "name") } ?: details?.let { str(it, "key") })
                    ?: str(step, "tool") ?: "",
                fromSymbol = fromTok?.let { str(it, "symbol") },
                toSymbol = toTok?.let { str(it, "symbol") },
                fromChainId = sAction?.let { str(it, "fromChainId") }?.toLongOrNull(),
                toChainId = sAction?.let { str(it, "toChainId") }?.toLongOrNull(),
                fromAmount = displayBig(sEstimate, "fromAmount")
                    ?: displayBig(sAction, "fromAmount"),
                toAmount = displayBig(sEstimate, "toAmount"),
                fromDecimals = decimals(fromTok),
                toDecimals = decimals(toTok),
                fromTokenAddress = fromTok?.let { str(it, "address") },
                toTokenAddress = toTok?.let { str(it, "address") },
            )
        }
        fun walk(steps: kotlinx.serialization.json.JsonArray?): List<RouteStep> {
            if (steps == null) return emptyList()
            return steps.flatMap { el ->
                val step = el as? JsonObject ?: return@flatMap emptyList()
                val children = step["includedSteps"] as? kotlinx.serialization.json.JsonArray
                if (!children.isNullOrEmpty()) walk(children) else listOf(parseStep(step))
            }
        }
        val routeSteps = walk(root["includedSteps"] as? kotlinx.serialization.json.JsonArray)

        // B18 fee lines: TOP-LEVEL estimate.feeCosts only (already the
        // concatenation of every step's — see FeeCost's netting note).
        val feeCosts = (estimate["feeCosts"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { el ->
                val fc = el as? JsonObject ?: return@mapNotNull null
                val token = fc["token"]?.jsonObject
                val feeSplit = fc["feeSplit"]?.jsonObject
                FeeCost(
                    name = str(fc, "name") ?: "Fee",
                    tokenSymbol = token?.let { str(it, "symbol") },
                    amount = big(fc, "amount"),
                    // B7 audit: aggregator decimals outside
                    // 0..36 are unknown (fee line omits the
                    // amount), never fed to TEN.pow.
                    tokenDecimals = token?.let { str(it, "decimals") }
                        ?.toIntOrNull()?.takeIf { it in 0..36 },
                    amountUsd = dec(fc, "amountUSD"),
                    percentage = dec(fc, "percentage"),
                    included = (fc["included"] as? kotlinx.serialization.json.JsonPrimitive)
                        ?.booleanOrNull ?: false,
                    integratorFeeAmount = feeSplit?.let { big(it, "integratorFee") },
                    lifiFeeAmount = feeSplit?.let { big(it, "lifiFee") },
                    description = str(fc, "description")?.takeIf { it.isNotBlank() },
                )
            } ?: emptyList()

        return SwapQuote(
            id = str(root, "id") ?: throw IllegalStateException("quote missing id"),
            tool = str(root, "tool") ?: "unknown",
            fromChainId = (str(action, "fromChainId") ?: throw IllegalStateException("quote missing fromChainId"))
                .toLongOrNull() ?: throw IllegalStateException("quote fromChainId is not a number"),
            toChainId = (str(action, "toChainId") ?: throw IllegalStateException("quote missing toChainId"))
                .toLongOrNull() ?: throw IllegalStateException("quote toChainId is not a number"),
            fromToken = str(fromTokenObj, "address") ?: throw IllegalStateException("quote missing fromToken address"),
            toToken = str(toTokenObj, "address") ?: throw IllegalStateException("quote missing toToken address"),
            fromAmount = big(action, "fromAmount") ?: throw IllegalStateException("quote missing fromAmount"),
            toAmount = big(estimate, "toAmount") ?: throw IllegalStateException("quote missing toAmount"),
            toAmountMin = big(estimate, "toAmountMin") ?: throw IllegalStateException("quote missing toAmountMin"),
            approvalAddress = str(estimate, "approvalAddress"),
            txTo = str(tx, "to") ?: throw IllegalStateException("quote missing tx to"),
            txData = str(tx, "data") ?: throw IllegalStateException("quote missing tx data"),
            txValue = big(tx, "value") ?: BigInteger.ZERO,
            txGasLimit = big(tx, "gasLimit"),
            fromAmountUsd = dec(estimate, "fromAmountUSD"),
            toAmountUsd = dec(estimate, "toAmountUSD"),
            gasCostUsd = gasCostTotal,
            toolDisplayName = (root["toolDetails"]?.jsonObject?.let { str(it, "name") })
                ?: str(root, "tool") ?: "unknown",
            routeSteps = routeSteps,
            feeCosts = feeCosts,
            gasCosts = (estimate["gasCosts"] as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { el ->
                    val g = el as? JsonObject ?: return@mapNotNull null
                    val token = g["token"]?.jsonObject
                    GasCost(
                        type = str(g, "type") ?: "",
                        amount = runCatching { big(g, "amount") }.getOrNull(),
                        tokenSymbol = token?.let { str(it, "symbol") },
                        tokenDecimals = token?.let { str(it, "decimals") }
                            ?.toIntOrNull()?.takeIf { it in 0..36 },
                        amountUsd = dec(g, "amountUSD"),
                    )
                } ?: emptyList(),
            executionDurationSec = str(estimate, "executionDuration")
                ?.toIntOrNull()?.takeIf { it > 0 },
            fromAddress = str(action, "fromAddress"),
            recipient = str(action, "toAddress"),
        )
    }

    /**
     * RECHECK F3 (CORE-050/146): one LI.FI `/status` read for a
     * broadcast swap — keyless, like every LI.FI call here.
     * [tool] is the quote's tool key, passed as the `bridge`
     * parameter LI.FI documents for status lookups. The parse
     * (including the identity check) is [LifiStatus.parse].
     */
    suspend fun getStatus(
        txHash: String,
        fromChainId: Long,
        toChainId: Long,
        tool: String? = null,
    ): LifiStatus.Status {
        val url = "$BASE/status".toHttpUrl().newBuilder()
            .addQueryParameter("txHash", txHash)
            .addQueryParameter("fromChain", fromChainId.toString())
            .addQueryParameter("toChain", toChainId.toString())
            .apply {
                if (!tool.isNullOrBlank()) addQueryParameter("bridge", tool)
            }
            .build()
        return LifiStatus.parse(getJson(url.toString()), txHash)
    }

    private suspend fun getJson(url: String): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { response ->
            val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                response.body,
                com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
            ) ?: throw IllegalStateException("empty LI.FI response")
            if (!response.isSuccessful) throw IllegalStateException("LI.FI HTTP ${response.code}")
            json.parseToJsonElement(text).jsonObject
        }
    }

    private suspend fun postJson(url: String, body: String): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                response.body,
                com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
            ) ?: throw IllegalStateException("empty LI.FI response")
            if (!response.isSuccessful) throw IllegalStateException("LI.FI HTTP ${response.code}")
            json.parseToJsonElement(text).jsonObject
        }
    }
}
