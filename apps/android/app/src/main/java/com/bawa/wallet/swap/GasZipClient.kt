package com.bawa.wallet.swap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.math.BigDecimal
import java.math.BigInteger

/**
 * gas.zip native-gas refuel quotes + sealed execution.
 *
 * Keyless `GET backend.gas.zip/v2/quotes/{depositChain}/
 * {depositWei}/{outboundChains}?from&to`. Native→native
 * only, small amounts ($0.25–$50 enforced from quote USD).
 *
 * Honesty: `expected` is an estimate with NO minimum
 * guarantee. The executable SwapQuote carries
 * estimateOnly=true; review says estimate/no minimum and
 * confirm stays disarmed until the user acknowledges.
 * Origin gas is priced by the caller when known; unknown
 * net ranks last and is never crowned Best.
 *
 * Sealed plan (live-evidenced 19 Dec 2026): deposit
 * contract admitted per origin chain in SpenderPolicy;
 * calldata deposit(uint256,bytes32) selector c9630cb0,
 * word1 exactly the destination short id, word2 the
 * recipient left-aligned + 12 zero bytes; root calldata
 * 01 + short id as two bytes; value exact; quote unexpired.
 */
object GasZipClient {

    private const val BASE = "https://backend.gas.zip/v2"

    const val DEPOSIT_CONTRACT =
        "0x2a37d63eadfe4b4682a3c28c1c2cd4f109cc2762"
    const val DEPOSIT_SELECTOR = "c9630cb0"

    /** Destination short ids for built-in chains, from
     *  GET /v2/chains 19 Dec 2026. Unknown destination =
     *  comparison/refusal, never runtime trust. */
    val SHORT_IDS: Map<Long, Int> = mapOf(
        1L to 255, 10L to 55, 56L to 14, 130L to 362,
        137L to 17, 143L to 511, 146L to 389, 999L to 430,
        4663L to 526, 5000L to 13, 5042L to 525, 8453L to 54,
        9745L to 506, 42161L to 57, 43114L to 15,
        59144L to 59, 534352L to 41,
    )

    val MIN_USD: BigDecimal = BigDecimal("0.25")
    val MAX_USD: BigDecimal = BigDecimal("50")

    private val json = Json { ignoreUnknownKeys = true }
    private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

    data class QuoteRequest(
        val depositChainId: Long,
        val outboundChainId: Long,
        val depositWei: BigInteger,
        val fromAddress: String,
        val toAddress: String,
        val fromNetwork: String,
        val toNetwork: String,
        val fromSymbol: String,
        val toSymbol: String,
        /** Origin gas USD when the caller has priced it;
         *  null keeps the net honestly unknown. */
        val originGasUsd: BigDecimal? = null,
        /** Deposit USD when caller knows it (bounds check
         *  also reads quote USD). */
        val depositUsd: BigDecimal? = null,
        val nowMillis: Long = System.currentTimeMillis(),
    )

    data class Quote(
        val cross: CrossQuote,
        val swapQuote: SwapQuote?,
        val depositTarget: String?,
        val calldata: String?,
        val destinationShortId: Int?,
    )

    suspend fun getQuote(request: QuoteRequest): Quote {
        require(request.depositWei.signum() > 0) { "deposit must be positive" }
        require(request.depositChainId != request.outboundChainId) {
            "gas refuel needs two different chains"
        }
        val url = "$BASE/quotes/${request.depositChainId}/" +
            "${request.depositWei}/${request.outboundChainId}"
        val httpUrl = url.toHttpUrl().newBuilder()
            .addQueryParameter("from", request.fromAddress)
            .addQueryParameter("to", request.toAddress)
            .build()
        val root = withContext(Dispatchers.IO) {
            val httpRequest = Request.Builder()
                .url(httpUrl)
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
                ) ?: throw IllegalStateException("empty gas.zip response")
                if (!response.isSuccessful) {
                    // Never surface raw upstream error text.
                    throw IllegalStateException(
                        "gas.zip unavailable (HTTP ${response.code})",
                    )
                }
                json.parseToJsonElement(text).jsonObject
            }
        }
        return parse(root, request)
    }

    fun parse(root: JsonObject, request: QuoteRequest): Quote {
        fun fail(msg: String): Nothing =
            throw IllegalStateException("gas.zip quote refused: $msg")
        val quotes = root["quotes"]?.jsonArray?.map { it.jsonObject }
            ?: fail("no quotes")
        val entry = quotes.firstOrNull {
            str(it, "chain")?.toLongOrNull() == request.outboundChainId
        } ?: fail("no quote for destination chain")
        if (str(entry, "error") != null) {
            // Illiquidity/disabled: source failure for
            // failover, wording is ours not upstream's.
            fail("no liquidity for this route")
        }
        val expected = big(entry, "expectedNative")
            ?: big(entry, "expected")
            ?: fail("no expected output")
        if (expected.signum() <= 0) fail("expected output is not positive")
        val usd = dec(entry, "usd")
        val speedSec = dec(entry, "speed")?.toInt()?.takeIf { it > 0 }
        val expiresSec = str(root, "expires")?.toLongOrNull()
        val rootCalldata = str(root, "calldata")

        val depositTxn = root["contractDepositTxn"]?.jsonObject
        val depositTarget = depositTxn?.let { str(it, "to") }
        val depositData = depositTxn?.let { str(it, "data") }
        val depositValue = depositTxn?.let { str(it, "value") }
            ?.removePrefix("0x")?.toBigIntegerOrNull(16)
        val shortId = SHORT_IDS[request.outboundChainId]
        val admittedTarget = SpenderPolicy.GASZIP_DEPOSIT_BY_CHAIN[
            request.depositChainId
        ]
        val depositUsd = request.depositUsd ?: usd
        val bindFailure: String? = when {
            depositTxn == null || depositData == null ->
                "gas.zip quote has no deposit transaction; comparison only"
            admittedTarget == null ->
                "gas.zip deposits aren't verified from this network yet"
            depositTarget == null ||
                !depositTarget.equals(admittedTarget, ignoreCase = true) ->
                "gas.zip deposit target is not the known contract"
            shortId == null ->
                "gas.zip destination isn't verified yet"
            depositValue != request.depositWei ->
                "gas.zip deposit value does not match the amount"
            !depositCalldataBinds(depositData, shortId, request.toAddress) ->
                "gas.zip deposit call can't be verified; comparison only"
            !rootCalldataBinds(rootCalldata, shortId) ->
                "gas.zip deposit call can't be verified; comparison only"
            expiresSec == null || expiresSec * 1000L <= request.nowMillis ->
                "gas.zip quote has expired; get a new quote"
            depositUsd == null ->
                "gas.zip amount can't be priced; comparison only"
            depositUsd < MIN_USD || depositUsd > MAX_USD ->
                "gas.zip refuel is $0.25–$50 per deposit"
            usd != null && usd > depositUsd.multiply(BigDecimal("1.05")) ->
                "gas.zip quote value can't be verified; comparison only"
            !request.fromAddress.equals(request.toAddress, ignoreCase = true) ->
                "gas.zip recipient must be your own address"
            else -> null
        }
        val executable = bindFailure == null
        val swapQuote = if (executable) {
            SwapQuote(
                id = "gaszip-${request.depositChainId}-" +
                    "${request.outboundChainId}-${request.depositWei}",
                tool = "gaszip",
                fromChainId = request.depositChainId,
                toChainId = request.outboundChainId,
                fromToken = "0x0000000000000000000000000000000000000000",
                toToken = "0x0000000000000000000000000000000000000000",
                fromAmount = request.depositWei,
                toAmount = expected,
                // Estimate placeholder — estimateOnly gates
                // every display; never a minimum.
                toAmountMin = expected,
                approvalAddress = null,
                txTo = depositTarget!!,
                txData = depositData!!,
                txValue = request.depositWei,
                txGasLimit = null,
                fromAmountUsd = depositUsd,
                toAmountUsd = usd,
                gasCostUsd = request.originGasUsd,
                toolDisplayName = "gas.zip",
                routeSteps = listOf(
                    RouteStep(
                        type = "bridge",
                        toolKey = "gaszip",
                        toolName = "gas.zip",
                        fromSymbol = request.fromSymbol,
                        toSymbol = request.toSymbol,
                        fromChainId = request.depositChainId,
                        toChainId = request.outboundChainId,
                        fromAmount = request.depositWei,
                        toAmount = expected,
                    ),
                ),
                feeCosts = listOf(
                    FeeCost(
                        name = "gas.zip spread (estimate)",
                        tokenSymbol = request.toSymbol,
                        amount = null,
                        tokenDecimals = null,
                        amountUsd = if (depositUsd != null && usd != null) {
                            (depositUsd - usd).max(BigDecimal.ZERO)
                        } else {
                            null
                        },
                        percentage = null,
                        included = true,
                    ),
                ),
                source = SwapQuote.SOURCE_GASZIP,
                executionDurationSec = speedSec,
                fromAddress = request.fromAddress,
                recipient = request.toAddress,
                estimateOnly = true,
                providerRef = shortId.toString(),
                expiresAtMillis = expiresSec?.times(1000L),
            )
        } else {
            null
        }
        return Quote(
            cross = CrossQuote(
                source = CrossSource.GASZIP,
                fromChainId = request.depositChainId,
                toChainId = request.outboundChainId,
                fromNetwork = request.fromNetwork,
                toNetwork = request.toNetwork,
                fromSymbol = request.fromSymbol,
                toSymbol = request.toSymbol,
                fromAmount = request.depositWei,
                toAmount = expected,
                toAmountMin = null,
                toAmountUsd = usd,
                gasCostUsd = request.originGasUsd,
                feesOnTopUsd = BigDecimal.ZERO,
                etaSec = speedSec,
                via = "gas.zip",
                executable = executable,
                limitation = bindFailure
                    ?: "Estimated gas delivery, no minimum guaranteed",
                expiresAtMillis = expiresSec?.times(1000L),
                quoteId = swapQuote?.id,
            ),
            swapQuote = swapQuote,
            depositTarget = depositTarget,
            calldata = depositData,
            destinationShortId = shortId,
        )
    }

    /** deposit(uint256 chainsBN, bytes32 toAddress):
     *  word1 exactly one short id, word2 recipient
     *  left-aligned + 12 zero bytes. No trailing bytes. */
    fun depositCalldataBinds(
        calldata: String?,
        shortId: Int?,
        recipient: String,
    ): Boolean {
        if (shortId == null) return false
        val body = calldata?.lowercase()?.removePrefix("0x") ?: return false
        if (body.length != 8 + 64 + 64) return false
        if (!body.startsWith(DEPOSIT_SELECTOR)) return false
        if (body.substring(8, 72).toBigIntegerOrNull(16) !=
            BigInteger.valueOf(shortId.toLong())
        ) return false
        val word2 = body.substring(72)
        val recipientHex = recipient.lowercase().removePrefix("0x")
        return word2 == recipientHex + "000000000000000000000000"
    }

    /** Root direct calldata: 01 + short id as two bytes. */
    fun rootCalldataBinds(calldata: String?, shortId: Int?): Boolean {
        if (shortId == null) return false
        val body = calldata?.lowercase()?.removePrefix("0x") ?: return false
        return body == "01" + shortId.toString(16).padStart(4, '0')
    }

    /** Deposit status by origin hash. Empty/identity
     *  mismatch = unknown; only an outbound delivery for
     *  the tracked destination renders received. */
    suspend fun getStatus(
        hash: String,
        originChainId: Long,
        destinationChainId: Long,
        recipient: String,
    ): LifiStatus.Status {
        val deposit = fetchJson("$BASE/deposit/$hash")
        val outbound = runCatching { fetchJson("$BASE/outbound/$hash") }
            .getOrNull()
        return parseStatus(
            deposit, outbound, hash, originChainId,
            destinationChainId, recipient,
        )
    }

    private suspend fun fetchJson(url: String): JsonObject =
        withContext(Dispatchers.IO) {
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
                ) ?: throw IllegalStateException("empty gas.zip status")
                if (!response.isSuccessful) {
                    throw IllegalStateException(
                        "gas.zip status HTTP ${response.code}",
                    )
                }
                json.parseToJsonElement(text).jsonObject
            }
        }

    fun parseStatus(
        deposit: JsonObject,
        outbound: JsonObject?,
        hash: String,
        originChainId: Long,
        destinationChainId: Long,
        recipient: String,
    ): LifiStatus.Status {
        fun status(state: LifiStatus.State, sub: String?) =
            LifiStatus.Status(state, sub, null, "gaszip", null)
        if (deposit.isEmpty()) {
            return status(LifiStatus.State.NOT_FOUND, null)
        }
        // Identity fields, when present, must be ours.
        val depositHash = str(deposit, "hash")
        if (depositHash != null &&
            !depositHash.equals(hash, ignoreCase = true)
        ) return status(LifiStatus.State.NOT_FOUND, null)
        val chain = str(deposit, "chain")?.toLongOrNull()
        if (chain != null && chain != originChainId) {
            return status(LifiStatus.State.NOT_FOUND, null)
        }
        val to = str(deposit, "to")
        if (to != null && recipient.isNotBlank() &&
            !to.equals(recipient, ignoreCase = true) &&
            !to.lowercase().contains(
                recipient.lowercase().removePrefix("0x"),
            )
        ) return status(LifiStatus.State.NOT_FOUND, null)
        val shortId = SHORT_IDS[destinationChainId]
        val shorts = deposit["shorts"]?.let {
            runCatching { it.jsonArray }.getOrNull()
        }?.mapNotNull {
            runCatching { it.jsonPrimitive.content.toIntOrNull() }
                .getOrNull()
        }
        if (shorts != null && shortId != null && shortId !in shorts) {
            return status(LifiStatus.State.NOT_FOUND, null)
        }
        val word = str(deposit, "status")?.uppercase()
        if (word == "CANCELLED") {
            return LifiStatus.Status(
                LifiStatus.State.FAILED, "CANCELLED",
                "Deposit cancelled", "gaszip", null,
            )
        }
        // Outbound delivery proof: a record naming the
        // destination chain/short with a tx hash.
        val outboundHash = outbound?.let {
            listOf("hash", "txHash", "outboundHash")
                .firstNotNullOfOrNull { key -> str(it, key) }
        }?.takeIf { it.startsWith("0x") && it.length == 66 }
        val outboundChain = outbound?.let {
            str(it, "chain")?.toLongOrNull()
                ?: str(it, "chainId")?.toLongOrNull()
        }
        val outboundShort = outbound?.let {
            str(it, "short")?.toIntOrNull()
        }
        val outboundWord = outbound?.let {
            str(it, "status")?.uppercase()
        }
        val outboundTo = outbound?.let { str(it, "to") }
        val delivered = outboundHash != null &&
            (outboundChain == destinationChainId ||
                (shortId != null && outboundShort == shortId)) &&
            (outboundTo == null || recipient.isBlank() ||
                outboundTo.equals(recipient, ignoreCase = true)) &&
            outboundWord in setOf(null, "CONFIRMED", "SUCCESS", "DONE")
        if (delivered) {
            return LifiStatus.Status(
                LifiStatus.State.DONE, "COMPLETED", null,
                "gaszip", outboundHash,
            )
        }
        return when (word) {
            "SEEN", "PENDING", "CONFIRMED", "PRIORITY" ->
                status(LifiStatus.State.PENDING, word)
            null -> status(LifiStatus.State.NOT_FOUND, null)
            else -> status(LifiStatus.State.UNKNOWN, word)
        }
    }

    private fun str(obj: JsonObject, key: String): String? =
        obj[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

    private fun big(obj: JsonObject, key: String): BigInteger? =
        str(obj, key)?.let {
            it.toBigIntegerOrNull()
                ?: it.toBigDecimalOrNull()?.toBigInteger()
        }

    private fun dec(obj: JsonObject, key: String): BigDecimal? =
        str(obj, key)?.toBigDecimalOrNull()
}
