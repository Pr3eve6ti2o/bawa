package com.bawa.wallet.swap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Mega (19 Dec 2026) — STON.fi TON swap simulation.
 *
 * Keyless `POST api.ston.fi/v1/swap/simulate` with QUERY
 * parameters (a JSON body answers "missing field
 * offer_address" — live-verified). The simulation states
 * ask/min-ask units, pool, router, fee percent, price
 * impact and gas params (forward gas vs estimated
 * consumption; the honest gas figure is consumption —
 * forward gas is attached TON, partly refunded).
 *
 * `/v1/assets` is a 20 MB / 42k-asset dump and is never
 * fetched in-app; symbols/decimals come from the
 * wallet's own token data, never from a remote symbol
 * (upstream now calls native TON "GRAM" — the user's
 * asset must not silently rename).
 *
 * Execution (executable-autoroutes) builds the swap
 * forward payload locally (TonStonSwap) — a remote
 * payload blob is never signed. Only bundled allowlisted
 * routers execute; unknown router/version/pool type
 * stays comparison with its limitation.
 */
object StonFiClient {

    private const val BASE = "https://api.ston.fi/v1"

    /** Native TON pseudo-address in STON.fi simulations. */
    const val TON_ADDRESS =
        "EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c"

    private val json = Json { ignoreUnknownKeys = true }
    private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

    data class QuoteRequest(
        val offerAddress: String,
        val askAddress: String,
        val units: BigInteger,
        /** Fraction, e.g. 0.01 = 1%. */
        val slippageTolerance: BigDecimal,
        val offerSymbol: String,
        val askSymbol: String,
        val askDecimals: Int,
        /** Caller-priced USD per whole ask token / TON;
         *  null keeps net honestly unknown. */
        val askUsdPrice: BigDecimal? = null,
        val tonUsdPrice: BigDecimal? = null,
    )

    data class Quote(
        val cross: CrossQuote,
        val routerAddress: String,
        val poolAddress: String?,
        val feePercent: BigDecimal?,
        val priceImpact: BigDecimal?,
        val forwardGasNano: BigInteger?,
        val estimatedGasNano: BigInteger?,
        val routerMajor: Int? = null,
        val routerMinor: Int? = null,
        val routerType: String? = null,
        val routerLocked: Boolean = false,
        val ptonMasterAddress: String? = null,
        val ptonWalletAddress: String? = null,
        val ptonVersion: String? = null,
        val offerJettonWallet: String? = null,
        val askJettonWallet: String? = null,
        val gasBudgetNano: BigInteger? = null,
        val feeUnits: BigInteger? = null,
        val fetchedAtMillis: Long = System.currentTimeMillis(),
    ) {
        val executable: Boolean get() = cross.executable
    }

    /**
     * Bundled router allowlist, live-evidenced 19 Dec 2026
     * simulate responses: v1.0 ConstantProduct (TON/USDT)
     * and v2.2 ConstantProduct (STON/USDT). A simulate
     * naming any other router/version/type is comparison
     * only — remote metadata never widens this list.
     */
    val ALLOWLISTED_ROUTERS: Map<String, Pair<Int, Int>> = mapOf(
        "EQB3ncyBUTjZUA5EnFKR5_EnOMI9V1tTEAAPaiU71gc4TiUt" to (1 to 0),
        "EQBigMnbY4NU1uwdvzertV5mv_yI7282R-ffW7XZFWPEVRDG" to (2 to 2),
    )

    /** Gas caps (nano): forward/budget above these refuse
     *  execution — simulation cannot drain attached TON. */
    val MAX_FORWARD_GAS_NANO: BigInteger = BigInteger("400000000")
    val MAX_GAS_BUDGET_NANO: BigInteger = BigInteger("600000000")

    suspend fun simulate(request: QuoteRequest): Quote {
        require(request.units.signum() > 0) { "units must be positive" }
        require(
            request.slippageTolerance > BigDecimal.ZERO &&
                request.slippageTolerance < BigDecimal.ONE,
        ) { "slippage tolerance out of range" }
        require(isTonAddress(request.offerAddress)) { "bad offer address" }
        require(isTonAddress(request.askAddress)) { "bad ask address" }
        val url = "$BASE/swap/simulate".toHttpUrl().newBuilder()
            .addQueryParameter("offer_address", request.offerAddress)
            .addQueryParameter("ask_address", request.askAddress)
            .addQueryParameter("units", request.units.toString())
            .addQueryParameter(
                "slippage_tolerance",
                request.slippageTolerance.stripTrailingZeros().toPlainString(),
            )
            .build()
        val root = withContext(Dispatchers.IO) {
            val httpRequest = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    com.bawa.wallet.net.MarketHttp.USER_AGENT,
                )
                .post(ByteArray(0).toRequestBody(null))
                .build()
            http.newCall(httpRequest).execute().use { response ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                ) ?: throw IllegalStateException("empty STON.fi response")
                if (!response.isSuccessful) {
                    throw IllegalStateException("STON.fi HTTP ${response.code}")
                }
                json.parseToJsonElement(text).jsonObject
            }
        }
        return parse(root, request)
    }

    fun parse(root: JsonObject, request: QuoteRequest): Quote {
        fun fail(msg: String): Nothing =
            throw IllegalStateException("STON.fi quote refused: $msg")
        if (str(root, "offer_address") != request.offerAddress) {
            fail("offer address does not match request")
        }
        if (str(root, "ask_address") != request.askAddress) {
            fail("ask address does not match request")
        }
        if (big(root, "offer_units") != request.units) {
            fail("offer units do not match request")
        }
        val askUnits = big(root, "ask_units") ?: fail("no ask units")
        val minAsk = big(root, "min_ask_units")
        if (askUnits.signum() <= 0) fail("ask units are not positive")
        if (minAsk != null && (minAsk.signum() <= 0 || minAsk > askUnits)) {
            fail("minimum ask is incoherent")
        }
        val router = str(root, "router_address")
            ?: root["router"]?.jsonObject?.let { str(it, "address") }
            ?: fail("no router address")
        if (!isTonAddress(router)) fail("router address is malformed")
        val gasParams = root["gas_params"]?.jsonObject
        val forwardGas = gasParams?.let { big(it, "forward_gas") }
        val estimatedGas = gasParams?.let {
            big(it, "estimated_gas_consumption")
        }
        val gasBudget = gasParams?.let { big(it, "gas_budget") }
        val routerObj = root["router"]?.jsonObject
        val routerMajor = routerObj?.let { str(it, "major_version") }
            ?.toIntOrNull()
        val routerMinor = routerObj?.let { str(it, "minor_version") }
            ?.toIntOrNull()
        val routerType = routerObj?.let { str(it, "router_type") }
        val routerLocked = routerObj?.let {
            str(it, "is_locked") == "true"
        } ?: false
        val offerWallet = str(root, "offer_jetton_wallet")
        val askWallet = str(root, "ask_jetton_wallet")
        val ptonWallet = routerObj?.let { str(it, "pton_wallet_address") }
        val allowlisted = ALLOWLISTED_ROUTERS.entries.firstOrNull {
            com.bawa.wallet.nonevm.TonCells.sameAddress(it.key, router)
        }?.value
        val limitation: String? = when {
            minAsk == null -> "STON.fi quote states no minimum; comparison only"
            allowlisted == null ->
                "This STON.fi router isn't verified yet; comparison only"
            routerMajor != allowlisted.first ||
                routerMinor != allowlisted.second ->
                "This STON.fi router version isn't verified; comparison only"
            routerType != "ConstantProduct" ->
                "This STON.fi pool type isn't verified; comparison only"
            routerLocked -> "This STON.fi pool is locked"
            forwardGas == null || forwardGas.signum() <= 0 ||
                forwardGas > MAX_FORWARD_GAS_NANO ->
                "STON.fi gas figure can't be verified; comparison only"
            gasBudget != null && gasBudget > MAX_GAS_BUDGET_NANO ->
                "STON.fi gas figure can't be verified; comparison only"
            askWallet == null || !isTonAddress(askWallet) ->
                "STON.fi route can't be verified; comparison only"
            else -> null
        }
        val toUsd = request.askUsdPrice?.let { price ->
            BigDecimal(askUnits)
                .movePointLeft(request.askDecimals)
                .multiply(price)
        }
        val gasUsd = if (estimatedGas != null && request.tonUsdPrice != null) {
            BigDecimal(estimatedGas)
                .movePointLeft(9)
                .multiply(request.tonUsdPrice)
        } else {
            null
        }
        return Quote(
            cross = CrossQuote(
                source = CrossSource.STONFI,
                fromChainId = null,
                toChainId = null,
                fromNetwork = "TON",
                toNetwork = "TON",
                fromSymbol = request.offerSymbol,
                toSymbol = request.askSymbol,
                fromAmount = request.units,
                toAmount = askUnits,
                toAmountMin = minAsk,
                toAmountUsd = toUsd,
                gasCostUsd = gasUsd,
                // Pool fee already inside ask_units.
                feesOnTopUsd = BigDecimal.ZERO,
                via = "STON.fi",
                executable = limitation == null,
                limitation = limitation,
            ),
            routerAddress = router,
            poolAddress = str(root, "pool_address"),
            feePercent = dec(root, "fee_percent"),
            priceImpact = dec(root, "price_impact"),
            forwardGasNano = forwardGas,
            estimatedGasNano = estimatedGas,
            routerMajor = routerMajor,
            routerMinor = routerMinor,
            routerType = routerType,
            routerLocked = routerLocked,
            ptonMasterAddress = routerObj?.let {
                str(it, "pton_master_address")
            },
            ptonWalletAddress = ptonWallet,
            ptonVersion = routerObj?.let { str(it, "pton_version") },
            offerJettonWallet = offerWallet,
            askJettonWallet = askWallet,
            gasBudgetNano = gasBudget,
            feeUnits = big(root, "fee_units"),
        )
    }

    enum class SwapStatus { PENDING, DONE, FAILED, UNKNOWN }

    /** Swap status by router/owner/queryId. NotFound and
     *  unknown shapes are pending/unknown, never success;
     *  only an explicit success/pay-out shape is DONE. */
    suspend fun swapStatus(
        routerAddress: String,
        ownerAddress: String,
        queryId: Long,
    ): SwapStatus {
        val url = "$BASE/swap/status".toHttpUrl().newBuilder()
            .addQueryParameter("router_address", routerAddress)
            .addQueryParameter("owner_address", ownerAddress)
            .addQueryParameter("query_id", queryId.toString())
            .build()
        val root = withContext(Dispatchers.IO) {
            val httpRequest = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    com.bawa.wallet.net.MarketHttp.USER_AGENT,
                )
                .get()
                .build()
            http.newCall(httpRequest).execute().use { response ->
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                ) ?: throw IllegalStateException("empty STON.fi status")
                if (!response.isSuccessful) {
                    throw IllegalStateException(
                        "STON.fi status HTTP ${response.code}",
                    )
                }
                json.parseToJsonElement(text).jsonObject
            }
        }
        return parseSwapStatus(root)
    }

    fun parseSwapStatus(root: JsonObject): SwapStatus {
        val type = str(root, "@type")?.lowercase()
        if (type == "notfound") return SwapStatus.PENDING
        val exitCode = str(root, "exit_code")?.toLongOrNull()
            ?: str(root, "exitCode")?.toLongOrNull()
        val coinsOut = big(root, "coins_out") ?: big(root, "coinsOut")
            ?: big(root, "ask_units")
        val word = (str(root, "status") ?: type)?.lowercase()
        return when {
            word in setOf("success", "succeeded", "done", "completed") ->
                SwapStatus.DONE
            exitCode == 0L && coinsOut != null && coinsOut.signum() > 0 ->
                SwapStatus.DONE
            word in setOf("failed", "failure", "refunded", "refund") ->
                SwapStatus.FAILED
            exitCode != null && exitCode != 0L -> SwapStatus.FAILED
            word in setOf("pending", "processing", "waiting") ->
                SwapStatus.PENDING
            else -> SwapStatus.UNKNOWN
        }
    }

    /** Friendly/raw TON address shape: 48-char base64url
     *  (EQ/UQ/kQ/0Q…) — shape only, checksum stays with
     *  the TON signer path. */
    fun isTonAddress(address: String): Boolean =
        address.length == 48 &&
            address.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    private fun str(obj: JsonObject, key: String): String? =
        obj[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

    private fun big(obj: JsonObject, key: String): BigInteger? =
        str(obj, key)?.toBigIntegerOrNull()

    private fun dec(obj: JsonObject, key: String): BigDecimal? =
        str(obj, key)?.toBigDecimalOrNull()
}
