package com.bawa.wallet.swap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Relay quote + execution client (keyless v2).
 *
 * Honesty constraints, live-verified 19 Dec 2026:
 *  - v2 keyless is throttled and retires 23 Feb 2027
 *    (deprecation block in every quote); v3 requires an
 *    API key. No embedded keys, so Relay is failure-
 *    isolated: one quote per fetch, 429/timeout = source
 *    unavailable, never a retry storm, never sole route.
 *  - currencyOut is already net of the relayer fee;
 *    fees.gas is origin gas on top. fees.relayer is
 *    relayerGas + relayerService — never add all three.
 *  - Gas top-up is bought from the input, so its USD
 *    value is received value in the net ranking.
 *  - Same-chain Relay swap calldata embeds nested
 *    approve calls — SwapService's approve-smuggling
 *    gate rightly blocks it, so same-chain Relay stays
 *    comparison-only. Cross-chain execution is sealed:
 *    exact approve (token-in) + deposit step, ABI-decoded
 *    depositNative/depositErc20 naming the owner and the
 *    protocol orderId, and protocol.v2.orderData bound
 *    to the request (input payment, output chain,
 *    recipient, currency, minimum/expected, no calls,
 *    future deadline, refunds to owner). Any deviation
 *    refuses executability; the quote may still show as
 *    comparison with its limitation.
 */
object RelayClient {

    private const val BASE = "https://api.relay.link"

    /** Standard Relay depository (protocol.v2 in /chains,
     *  19 Dec 2026; Mantle/Linea differ — SpenderPolicy). */
    const val DEPOSITORY = "0x4cd00e387622c35bddb9b4c962c136462338bc31"

    const val DEPOSIT_NATIVE_SELECTOR = "49290c1c"
    const val DEPOSIT_ERC20_SELECTOR = "e8017952"

    /** protocol.v2 chain slugs per built-in id, from
     *  GET /chains 19 Dec 2026. orderData speaks slugs;
     *  an unmapped chain can never bind, so it can never
     *  execute. */
    val CHAIN_SLUGS: Map<Long, String> = mapOf(
        1L to "ethereum", 10L to "optimism", 56L to "bnb",
        130L to "unichain", 137L to "polygon", 143L to "monad",
        146L to "sonic", 999L to "hyperevm", 4663L to "robinhood",
        5000L to "mantle", 5042L to "arc", 8453L to "base",
        9745L to "plasma", 42161L to "arbitrum",
        43114L to "avalanche", 59144L to "linea",
        534352L to "scroll",
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

    class ThrottledException :
        IllegalStateException("Relay is rate-limiting keyless quotes")

    data class QuoteRequest(
        val user: String,
        val originChainId: Long,
        val destinationChainId: Long,
        val originCurrency: String,
        val destinationCurrency: String,
        val amount: BigInteger,
        val recipient: String,
        val fromNetwork: String,
        val toNetwork: String,
        val fromSymbol: String,
        val toSymbol: String,
        val topupGas: Boolean = false,
        /** USD micro-units (1_000_000 = $1), Relay cap $10. */
        val topupGasAmountMicroUsd: Long? = null,
        val nowMillis: Long = System.currentTimeMillis(),
    )

    /** A validated Relay quote. [swapQuote] non-null only
     *  when the sealed cross-chain plan bound completely;
     *  that is the only Relay shape the executor accepts. */
    data class Quote(
        val cross: CrossQuote,
        val swapQuote: SwapQuote?,
        val requestId: String?,
        val orderId: String?,
        val stepIds: List<String>,
        val mainTarget: String?,
        val approveSpender: String?,
        val approveAmount: BigInteger?,
    )

    suspend fun getQuote(request: QuoteRequest): Quote {
        require(request.amount.signum() > 0) { "amount must be positive" }
        request.topupGasAmountMicroUsd?.let {
            require(it in 1..10_000_000L) { "topupGasAmount out of Relay range" }
        }
        val body = buildJsonObject {
            put("user", request.user)
            put("originChainId", request.originChainId)
            put("destinationChainId", request.destinationChainId)
            put("originCurrency", request.originCurrency)
            put("destinationCurrency", request.destinationCurrency)
            put("amount", request.amount.toString())
            put("tradeType", "EXACT_INPUT")
            put("recipient", request.recipient)
            if (request.topupGas) {
                put("topupGas", true)
                request.topupGasAmountMicroUsd?.let {
                    put("topupGasAmount", it.toString())
                }
            }
        }.toString()
        val root = withContext(Dispatchers.IO) {
            val httpRequest = Request.Builder()
                .url("$BASE/quote/v2")
                .header(
                    "User-Agent",
                    com.bawa.wallet.net.MarketHttp.USER_AGENT,
                )
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(httpRequest).execute().use { response ->
                if (response.code == 429) throw ThrottledException()
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                ) ?: throw IllegalStateException("empty Relay response")
                if (!response.isSuccessful) {
                    throw IllegalStateException("Relay HTTP ${response.code}")
                }
                json.parseToJsonElement(text).jsonObject
            }
        }
        return parse(root, request)
    }

    /** Relay intent status for a tracked requestId. Only
     *  success/refund are final; everything else (waiting,
     *  depositing, pending, submitted, failure, unknown
     *  words) is non-terminal. Raw fail text never surfaces. */
    suspend fun getStatus(
        requestId: String,
        originChainId: Long,
        destinationChainId: Long,
    ): LifiStatus.Status {
        val root = withContext(Dispatchers.IO) {
            val httpRequest = Request.Builder()
                .url("$BASE/intents/status/v3?requestId=$requestId")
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
                ) ?: throw IllegalStateException("empty Relay status")
                if (!response.isSuccessful) {
                    throw IllegalStateException("Relay status HTTP ${response.code}")
                }
                json.parseToJsonElement(text).jsonObject
            }
        }
        return parseStatus(root, originChainId, destinationChainId)
    }

    fun parseStatus(
        root: JsonObject,
        originChainId: Long,
        destinationChainId: Long,
    ): LifiStatus.Status {
        // Identity: when the response names chains, they
        // must be the tracked ones — another intent's
        // success is never ours.
        val origin = str(root, "originChainId")?.toLongOrNull()
        val destination = str(root, "destinationChainId")?.toLongOrNull()
        if ((origin != null && origin != originChainId) ||
            (destination != null && destination != destinationChainId)
        ) {
            return LifiStatus.Status(
                LifiStatus.State.NOT_FOUND, null, null, "relay", null,
            )
        }
        val word = str(root, "status")?.lowercase()
        val state = when (word) {
            "success" -> LifiStatus.State.DONE
            "refund", "refunded" -> LifiStatus.State.FAILED
            "waiting", "depositing", "pending", "submitted",
            "failure", "delayed", "fallback" -> LifiStatus.State.PENDING
            null -> LifiStatus.State.NOT_FOUND
            else -> LifiStatus.State.UNKNOWN
        }
        val receiving = root["txHashes"]?.let {
            runCatching { it.jsonArray }.getOrNull()
        }?.firstOrNull()?.let {
            runCatching { it.jsonPrimitive.content }.getOrNull()
        }?.takeIf { it.startsWith("0x") && it.length == 66 }
        return LifiStatus.Status(
            state = state,
            substatus = when (word) {
                "refund", "refunded" -> "REFUNDED"
                "success" -> "COMPLETED"
                else -> word?.uppercase()
            },
            // Never raw upstream fail text in the UI.
            message = if (state == LifiStatus.State.FAILED) {
                "Refunded to your sending address"
            } else {
                null
            },
            tool = "relay",
            receivingTxHash = receiving,
        )
    }

    /** Pure parse + identity validation, unit-tested
     *  against recorded live shapes. Identity mismatch
     *  refuses the quote outright; execution-shape
     *  mismatch keeps it comparison-only with a limitation. */
    fun parse(root: JsonObject, request: QuoteRequest): Quote {
        val details = root["details"]?.jsonObject
            ?: throw IllegalStateException("Relay quote missing details")
        fun fail(msg: String): Nothing =
            throw IllegalStateException("Relay quote refused: $msg")

        val sender = str(details, "sender") ?: fail("no sender")
        if (!sender.equals(request.user, ignoreCase = true)) {
            fail("sender does not match request")
        }
        val recipient = str(details, "recipient") ?: fail("no recipient")
        if (!recipient.equals(request.recipient, ignoreCase = true)) {
            fail("recipient does not match request")
        }
        val currencyIn = details["currencyIn"]?.jsonObject ?: fail("no currencyIn")
        val currencyOut = details["currencyOut"]?.jsonObject ?: fail("no currencyOut")
        checkCurrency(
            currencyIn, request.originChainId,
            request.originCurrency, request.amount, "currencyIn",
        )
        val outAmount = big(currencyOut, "amount") ?: fail("no output amount")
        val outMin = big(currencyOut, "minimumAmount")
        if (outAmount.signum() <= 0) fail("output is not positive")
        if (outMin != null && (outMin.signum() <= 0 || outMin > outAmount)) {
            fail("minimum output is incoherent")
        }
        checkCurrency(
            currencyOut, request.destinationChainId,
            request.destinationCurrency, null, "currencyOut",
        )

        val fees = root["fees"]?.jsonObject
        val gasUsd = fees?.get("gas")?.jsonObject?.let { dec(it, "amountUsd") }
        val relayerUsd = fees?.get("relayer")?.jsonObject
            ?.let { dec(it, "amountUsd") }
        val topup = details["currencyGasTopup"]?.jsonObject
        val topupUsd = topup?.let { dec(it, "amountUsd") }
        val topupAmount = topup?.let { big(it, "amount") }
        if (request.topupGas && topup == null &&
            request.originChainId != request.destinationChainId &&
            !SwapService.isNative(request.destinationCurrency)
        ) {
            fail("gas top-up requested but not in quote")
        }

        val steps = root["steps"]?.jsonArray?.map { it.jsonObject }
            ?: fail("no steps")
        if (steps.isEmpty()) fail("no steps")
        val stepIds = steps.map { str(it, "id") ?: fail("step without id") }
        var approveSpender: String? = null
        var approveAmount: BigInteger? = null
        var approveCount = 0
        var mainTarget: String? = null
        var mainValue: BigInteger? = null
        var mainData: String? = null
        var mainFrom: String? = null
        var mainChainId: Long? = null
        var mainCount = 0
        var signatureStep = false
        var unknownStep = false
        for (step in steps) {
            val id = str(step, "id").orEmpty()
            if (str(step, "kind") == "signature") signatureStep = true
            if (id !in setOf("approve", "deposit", "swap", "send")) {
                unknownStep = true
            }
            val items = step["items"]?.jsonArray ?: continue
            if (items.size != 1) unknownStep = true
            for (item in items) {
                val data = item.jsonObject["data"]?.jsonObject ?: continue
                val to = str(data, "to")
                val calldata = str(data, "data").orEmpty()
                if (id == "approve") {
                    approveCount++
                    val decoded = decodeApprove(calldata)
                        ?: fail("approve step is not an exact approve")
                    approveSpender = decoded.first
                    approveAmount = decoded.second
                    if (!to.equals(request.originCurrency, ignoreCase = true)) {
                        fail("approve step does not target the input token")
                    }
                } else if (id in setOf("deposit", "swap", "send")) {
                    mainCount++
                    mainTarget = to
                    mainFrom = str(data, "from")
                    mainChainId = str(data, "chainId")?.toLongOrNull()
                    mainValue = str(data, "value")?.toBigIntegerOrNull()
                    mainData = calldata
                }
            }
        }
        if (approveAmount != null && approveAmount != request.amount) {
            fail("approve amount is not the exact input amount")
        }

        val crossChain = request.originChainId != request.destinationChainId
        val nativeIn = SwapService.isNative(request.originCurrency)
        val depository = SpenderPolicy.RELAY_DEPOSITORY_BY_CHAIN[
            request.originChainId
        ]
        val protocol = root["protocol"]?.jsonObject
            ?.get("v2")?.jsonObject
        val orderId = protocol?.let { str(it, "orderId") }
        val requestId = str(root, "requestId")

        // Sealed-plan binding. Every check must pass; the
        // first failure becomes the comparison limitation.
        val bindFailure: String? = when {
            !crossChain ->
                "Relay same-chain route is shown for price comparison; " +
                    "execution stays with LI.FI/KyberSwap"
            signatureStep ->
                "Relay signature steps are not enabled in this wallet"
            unknownStep || mainCount != 1 || approveCount > 1 ->
                "Relay route shape can't be verified; comparison only"
            depository == null ->
                "Relay deposit target is not a known depository"
            mainTarget == null ||
                !mainTarget.equals(depository, ignoreCase = true) ->
                "Relay deposit target is not the known depository"
            approveSpender != null &&
                !approveSpender.equals(depository, ignoreCase = true) ->
                "Relay approve spender is not the known depository"
            nativeIn && approveCount != 0 ->
                "Relay native route asks for an approval; comparison only"
            !nativeIn && approveCount != 1 ->
                "Relay token route has no exact approval; comparison only"
            mainFrom != null &&
                !mainFrom.equals(request.user, ignoreCase = true) ->
                "Relay deposit spends from a different address"
            mainChainId != null && mainChainId != request.originChainId ->
                "Relay deposit is for a different network"
            // BH-S10: a zero-amount native route with a
            // missing value field passed the equality below
            // (null != 0 is false in the comparison shape)
            // and reached mainValue!! — refuse it here.
            mainValue == null ->
                "Relay deposit value is missing; comparison only"
            mainValue != if (nativeIn) request.amount else BigInteger.ZERO ->
                "Relay deposit value does not match the amount"
            outMin == null ->
                "Relay quote states no minimum; comparison only"
            requestId.isNullOrBlank() || orderId.isNullOrBlank() ->
                "Relay quote can't be tracked; comparison only"
            !depositCalldataBinds(
                mainData, nativeIn, request, orderId,
            ) ->
                "Relay deposit call can't be verified; comparison only"
            !orderDataBinds(protocol, request, outAmount, outMin, depository) ->
                "Relay order terms can't be verified; comparison only"
            else -> null
        }
        val executable = bindFailure == null
        val via = buildString {
            append("Relay")
            if (topup != null) append(" + gas top-up")
        }
        val swapQuote = if (executable) {
            SwapQuote(
                id = "relay-$requestId",
                tool = "relay",
                fromChainId = request.originChainId,
                toChainId = request.destinationChainId,
                fromToken = request.originCurrency,
                toToken = request.destinationCurrency,
                fromAmount = request.amount,
                toAmount = outAmount,
                toAmountMin = outMin!!,
                approvalAddress = approveSpender,
                txTo = mainTarget!!,
                txData = mainData!!,
                txValue = mainValue!!,
                txGasLimit = null,
                fromAmountUsd = dec(currencyIn, "amountUsd"),
                toAmountUsd = dec(currencyOut, "amountUsd"),
                gasCostUsd = gasUsd,
                toolDisplayName = "Relay",
                routeSteps = listOf(
                    RouteStep(
                        type = "bridge",
                        toolKey = "relay",
                        toolName = "Relay",
                        fromSymbol = request.fromSymbol,
                        toSymbol = request.toSymbol,
                        fromChainId = request.originChainId,
                        toChainId = request.destinationChainId,
                        fromAmount = request.amount,
                        toAmount = outAmount,
                    ),
                ),
                feeCosts = listOfNotNull(
                    relayerUsd?.let {
                        FeeCost(
                            name = "Relay relayer fee",
                            tokenSymbol = request.fromSymbol,
                            amount = null,
                            tokenDecimals = null,
                            amountUsd = it,
                            percentage = null,
                            included = true,
                        )
                    },
                    topupUsd?.let {
                        FeeCost(
                            name = "Gas top-up received",
                            tokenSymbol = request.toSymbol,
                            amount = topupAmount,
                            tokenDecimals = null,
                            amountUsd = it,
                            percentage = null,
                            included = true,
                        )
                    },
                ),
                source = SwapQuote.SOURCE_RELAY,
                executionDurationSec = str(details, "timeEstimate")
                    ?.toIntOrNull()?.takeIf { it > 0 },
                fromAddress = sender,
                recipient = recipient,
                providerRef = requestId,
                orderId = orderId,
                extraReceivedUsd = topupUsd,
                providerTerms = protocol?.get("orderData")?.toString(),
            )
        } else {
            null
        }
        return Quote(
            cross = CrossQuote(
                source = CrossSource.RELAY,
                fromChainId = request.originChainId,
                toChainId = request.destinationChainId,
                fromNetwork = request.fromNetwork,
                toNetwork = request.toNetwork,
                fromSymbol = request.fromSymbol,
                toSymbol = request.toSymbol,
                fromAmount = request.amount,
                toAmount = outAmount,
                toAmountMin = outMin,
                toAmountUsd = dec(currencyOut, "amountUsd"),
                gasCostUsd = gasUsd,
                feesOnTopUsd = BigDecimal.ZERO,
                extraReceivedUsd = topupUsd,
                etaSec = str(details, "timeEstimate")?.toIntOrNull()
                    ?.takeIf { it > 0 },
                via = via,
                executable = executable,
                limitation = bindFailure,
                quoteId = swapQuote?.id,
            ),
            swapQuote = swapQuote,
            requestId = requestId,
            orderId = orderId,
            stepIds = stepIds,
            mainTarget = mainTarget,
            approveSpender = approveSpender,
            approveAmount = approveAmount,
        )
    }

    /** Exact ABI decode of the deposit call:
     *  depositNative(address depositor, bytes32 id) or
     *  depositErc20(address,address token,uint256,bytes32).
     *  Depositor must be the owner/recipient, token/amount
     *  exact, id the protocol orderId. No trailing bytes. */
    fun depositCalldataBinds(
        calldata: String?,
        nativeIn: Boolean,
        request: QuoteRequest,
        orderId: String?,
    ): Boolean {
        val body = calldata?.lowercase()?.removePrefix("0x") ?: return false
        val order = orderId?.lowercase()?.removePrefix("0x") ?: return false
        if (order.length != 64) return false
        fun addressWord(word: String): String? {
            if (word.length != 64) return null
            if (!word.startsWith("000000000000000000000000")) return null
            return "0x" + word.substring(24)
        }
        return if (nativeIn) {
            body.length == 8 + 64 + 64 &&
                body.startsWith(DEPOSIT_NATIVE_SELECTOR) &&
                addressWord(body.substring(8, 72))
                    ?.equals(request.recipient, ignoreCase = true) == true &&
                body.substring(72) == order
        } else {
            body.length == 8 + 64 * 4 &&
                body.startsWith(DEPOSIT_ERC20_SELECTOR) &&
                addressWord(body.substring(8, 72))
                    ?.equals(request.recipient, ignoreCase = true) == true &&
                addressWord(body.substring(72, 136))
                    ?.equals(request.originCurrency, ignoreCase = true) == true &&
                body.substring(136, 200).toBigIntegerOrNull(16) ==
                    request.amount &&
                body.substring(200) == order
        }
    }

    /** protocol.v2.orderData binding: the terms the
     *  depository escrow actually settles against. */
    private fun orderDataBinds(
        protocol: JsonObject?,
        request: QuoteRequest,
        outAmount: BigInteger,
        outMin: BigInteger?,
        depository: String?,
    ): Boolean {
        if (protocol == null || outMin == null || depository == null) {
            return false
        }
        val originSlug = CHAIN_SLUGS[request.originChainId] ?: return false
        val destSlug = CHAIN_SLUGS[request.destinationChainId] ?: return false
        val orderData = protocol["orderData"]?.jsonObject ?: return false
        val paymentDetails = protocol["paymentDetails"]?.jsonObject
            ?: return false
        if (str(paymentDetails, "chainId") != originSlug) return false
        if (!str(paymentDetails, "depository")
                .equals(depository, ignoreCase = true)
        ) return false
        if (!currencyMatches(
                str(paymentDetails, "currency"), request.originCurrency,
            )
        ) return false
        if (big(paymentDetails, "amount") != request.amount) return false

        val inputs = orderData["inputs"]?.jsonArray ?: return false
        if (inputs.size != 1) return false
        val input = inputs[0].jsonObject
        val payment = input["payment"]?.jsonObject ?: return false
        if (str(payment, "chainId") != originSlug) return false
        if (!currencyMatches(str(payment, "currency"), request.originCurrency)) {
            return false
        }
        if (big(payment, "amount") != request.amount) return false
        // Refunds, when stated, must return to the owner.
        input["refunds"]?.jsonArray?.forEach { refund ->
            val r = refund.jsonObject
            if (!str(r, "recipient")
                    .equals(request.recipient, ignoreCase = true)
            ) return false
        }
        val output = orderData["output"]?.jsonObject ?: return false
        if (str(output, "chainId") != destSlug) return false
        val calls = output["calls"]?.jsonArray
        if (calls != null && calls.isNotEmpty()) return false
        val deadline = str(output, "deadline")?.toLongOrNull() ?: return false
        if (deadline * 1000L <= request.nowMillis) return false
        val payments = output["payments"]?.jsonArray ?: return false
        // One payment to the owner for the reviewed output;
        // a second payment is the gas top-up leg, also to
        // the owner, never to anyone else.
        if (payments.isEmpty() || payments.size > 2) return false
        var mainBound = false
        for (entry in payments) {
            val p = entry.jsonObject
            if (!str(p, "recipient")
                    .equals(request.recipient, ignoreCase = true)
            ) return false
            if (currencyMatches(
                    str(p, "currency"), request.destinationCurrency,
                ) &&
                big(p, "minimumAmount") == outMin &&
                big(p, "expectedAmount") == outAmount
            ) {
                mainBound = true
            }
        }
        return mainBound
    }

    /** Executor re-binding from retained orderData terms. */
    fun orderTermsBind(
        termsJson: String?,
        request: QuoteRequest,
        outAmount: BigInteger,
        outMin: BigInteger?,
        depository: String?,
    ): Boolean {
        val orderData = termsJson?.let {
            runCatching { json.parseToJsonElement(it).jsonObject }
                .getOrNull()
        } ?: return false
        val protocol = buildJsonObject {
            put("orderData", orderData)
            put("paymentDetails", buildJsonObject {
                put("chainId", CHAIN_SLUGS[request.originChainId] ?: "")
                put("depository", depository ?: "")
                put("currency", request.originCurrency)
                put("amount", request.amount.toString())
            })
        }
        return orderDataBinds(protocol, request, outAmount, outMin, depository)
    }

    private fun currencyMatches(stated: String?, requested: String): Boolean =
        stated != null && (stated.equals(requested, ignoreCase = true) ||
            (SwapService.isNative(stated) && SwapService.isNative(requested)))

    private fun checkCurrency(
        entry: JsonObject,
        chainId: Long,
        currency: String,
        amount: BigInteger?,
        label: String,
    ) {
        val meta = entry["currency"]?.jsonObject
            ?: throw IllegalStateException("Relay quote refused: $label missing currency")
        val entryChain = str(meta, "chainId")?.toLongOrNull()
        if (entryChain != chainId) {
            throw IllegalStateException(
                "Relay quote refused: $label chain $entryChain != $chainId",
            )
        }
        val address = str(meta, "address")
            ?: throw IllegalStateException("Relay quote refused: $label missing address")
        val matches = address.equals(currency, ignoreCase = true) ||
            (SwapService.isNative(address) && SwapService.isNative(currency))
        if (!matches) {
            throw IllegalStateException(
                "Relay quote refused: $label currency does not match request",
            )
        }
        if (amount != null && big(entry, "amount") != amount) {
            throw IllegalStateException(
                "Relay quote refused: $label amount does not match request",
            )
        }
    }

    /** approve(address,uint256) exact decode. */
    fun decodeApprove(calldata: String): Pair<String, BigInteger>? {
        val body = calldata.lowercase().removePrefix("0x")
        if (body.length != 8 + 64 + 64) return null
        if (!body.startsWith(SwapService.APPROVE_SELECTOR)) return null
        val spenderWord = body.substring(8, 72)
        if (!spenderWord.startsWith("000000000000000000000000")) return null
        val spender = "0x" + spenderWord.substring(24)
        val amount = body.substring(72).toBigIntegerOrNull(16) ?: return null
        return spender to amount
    }

    private fun str(obj: JsonObject, key: String): String? =
        obj[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

    private fun big(obj: JsonObject, key: String): BigInteger? =
        str(obj, key)?.toBigIntegerOrNull()

    private fun dec(obj: JsonObject, key: String): BigDecimal? =
        str(obj, key)?.toBigDecimalOrNull()
}
