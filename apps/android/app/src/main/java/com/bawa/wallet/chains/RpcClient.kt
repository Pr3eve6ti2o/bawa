package com.bawa.wallet.chains

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigInteger

class RpcException(message: String) : Exception(message)

/**
 * SA-05: exception messages never carry a raw provider
 * body or endpoint URL. What survives is only the
 * classification vocabulary downstream mappers key on
 * (SendErrorPresentation kinds: insufficient funds /
 * revert / rejected / transport / HTTP code) — the safety
 * taxonomy is unchanged, the raw text is gone.
 */
object RpcErrorText {
    private val MARKERS = listOf(
        "insufficient funds",
        "execution reverted",
        "revert",
        "broadcast rejected",
        "rejected by",
        "out of gas",
        "sequence mismatch",
        "unable to resolve host",
        "failed to connect",
        "connection reset",
        "network is unreachable",
        "timed out",
        "timeout",
    )

    fun sanitize(raw: String?): String {
        val text = raw.orEmpty()
        val lower = text.lowercase()
        val kept = MARKERS.filter { it in lower }
            .filterNot { it == "revert" && "execution reverted" in lower }
        val http = Regex("HTTP ([0-9]{3})").find(text)
            ?.let { "HTTP " + it.groupValues[1] }
        val parts = kept + listOfNotNull(http)
        return if (parts.isEmpty()) "request failed"
            else parts.joinToString(", ")
    }
}

/**
 * Minimal JSON-RPC client for one chain, with endpoint failover.
 *
 * Failover policy: endpoints are tried in order; an endpoint that throws or
 * returns a JSON-RPC error is marked failed for a cooldown and the next is
 * tried. On first successful contact the endpoint's eth_chainId is verified
 * against the expected chain (wrong-network endpoints are rejected for good).
 *
 * DEEP-F01: for state-changing methods ([STATE_CHANGING_METHODS]) the
 * verification runs BEFORE the method is executed on an endpoint that
 * has not been verified yet — a signed transaction is never transmitted
 * to an unverified endpoint. Read-only methods keep the original order
 * (execute, then verify before the result is trusted/returned), so read
 * behaviour and failover semantics are unchanged.
 */
class RpcClient(
    val chain: Chain,
    private val http: OkHttpClient = defaultHttp(),
    // IMPORTEDB8 (A5): the override save path probes a candidate
    // endpoint through a chain copy carrying only that URL;
    // the probe must not consult the installed overrides or
    // the OLD override could answer for the candidate.
    private val ignoreOverrides: Boolean = false,
) {
    private val json = Json { ignoreUnknownKeys = true }
    // AUD-036: RpcClient instances are shared across coroutines
    // (balances, history, sends race on the same client); plain
    // HashMap/HashSet here raced — a lost cooldown write or a
    // corrupted bucket under concurrent access.
    private val failedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val verifiedEndpoints = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    companion object {
        private const val COOLDOWN_MS = 30_000L

        /**
         * DEEP-F01: JSON-RPC methods that change chain state when
         * an endpoint executes them. These are verified-before-
         * execution in [call]; everything else is a read whose
         * result is only trusted after verification, as before.
         */
        private val STATE_CHANGING_METHODS = setOf("eth_sendRawTransaction")
        fun defaultHttp(): OkHttpClient = com.bawa.wallet.net.HouseHttp.client(10, 20)
    }

    suspend fun call(method: String, params: JsonArray): JsonElement {
        var lastError: Exception? = null
        for (url in orderedEndpoints()) {
            try {
                // DEEP-F01: state-changing methods are gated on
                // chain verification BEFORE execution (see class
                // doc). verifyChainId throws on a wrong network,
                // which poisons the endpoint and fails over below —
                // the method itself never reaches that endpoint.
                if (method in STATE_CHANGING_METHODS && url !in verifiedEndpoints) {
                    verifyChainId(url)
                }
                val result = rawCall(url, method, params)
                if (url !in verifiedEndpoints) verifyChainId(url)
                return result
            } catch (e: CancellationException) {
                // DEEP-F02: cancellation is not an endpoint
                // failure. The blanket catch used to convert a
                // cancelled caller (screen closed, refresh
                // superseded) into "try the next endpoint" and
                // finally into an RpcException, so cancelled work
                // kept issuing network calls. Rethrow untouched:
                // no failover, no cooldown write.
                throw e
            } catch (e: Exception) {
                lastError = e
                // AUD-035: a generic failure may only RAISE an
                // entry. verifyChainId poisons a wrong-network
                // endpoint with Long.MAX_VALUE ("rejected for
                // good" per the class doc); the unconditional
                // write here used to clobber that poison back
                // to a 30-second cooldown whenever a later call
                // raced the verification failure.
                failedUntil.merge(
                    url,
                    System.currentTimeMillis() + COOLDOWN_MS,
                ) { existing, offered -> maxOf(existing, offered) }
            }
        }
        throw RpcException(
            "all RPC endpoints failed for ${chain.name}: " +
                RpcErrorText.sanitize(lastError?.message),
        )
    }

    private fun orderedEndpoints(): List<String> {
        val now = System.currentTimeMillis()
        // IMPORTEDB8 (A5): the user's own endpoint for this chain
        // is tried first; the bundled endpoints remain as
        // failover (stated in Settings → Networks). The
        // cooldown/poison discipline below applies to the
        // override exactly as to a bundled endpoint — a
        // wrong-network override is poisoned for the session
        // by verifyChainId like any other.
        val override = if (ignoreOverrides) {
            null
        } else {
            RpcOverrides.forChain(chain.chainId)
        }
        val endpoints = if (override != null && override !in chain.rpcUrls) {
            listOf(override) + chain.rpcUrls
        } else {
            chain.rpcUrls
        }
        val healthy = endpoints.filter { (failedUntil[it] ?: 0) <= now }
        if (healthy.isNotEmpty()) return healthy
        // DEEP-F08: every endpoint is inside a failure window.
        // The fallback may retry endpoints whose window is a
        // transient cooldown early, but an endpoint poisoned
        // with Long.MAX_VALUE was rejected for good (wrong
        // network, see verifyChainId) and stays rejected — the
        // old fallback returned ALL endpoints, poison included,
        // so a known-wrong endpoint was retried on every call.
        // If every endpoint is poisoned the list is empty and
        // call() reports all endpoints failed without touching
        // the network.
        return endpoints.filter { (failedUntil[it] ?: 0) != Long.MAX_VALUE }
    }

    private suspend fun verifyChainId(url: String) {
        val result = rawCall(url, "eth_chainId", buildJsonArray { })
        val actual = Hex.parseLong(result.jsonPrimitive.content)
        if (actual != chain.chainId) {
            // Poison the endpoint permanently for this session by keeping it failed.
            failedUntil[url] = Long.MAX_VALUE
            throw RpcException("endpoint reports chainId $actual, expected ${chain.chainId}")
        }
        verifiedEndpoints.add(url)
    }

    private suspend fun rawCall(url: String, method: String, params: JsonArray): JsonElement =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", method)
                put("params", params)
            }
            val request = Request.Builder()
                .url(url)
                .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw RpcException("HTTP ${response.code}")
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                ) ?: throw RpcException("empty response")
                val parsed = json.parseToJsonElement(text).jsonObject
                // DL-100: some nodes emit an explicit
                // "error": null on success — in
                // kotlinx.serialization that member is JsonNull,
                // a non-null JsonElement, so the old ?.let fired
                // on it and threw away a good response (and
                // marked the endpoint failed). Only a non-null
                // error member is an RPC error.
                parsed["error"]?.takeIf { it !is JsonNull }?.let { err ->
                    // SA-05: only the sanitized classification
                    // vocabulary survives, never the raw body.
                    val detail = (err as? JsonObject)
                        ?.get("message")?.jsonPrimitive?.content
                    throw RpcException(
                        "RPC error: " + RpcErrorText.sanitize(detail),
                    )
                }
                parsed["result"] ?: throw RpcException("no result")
            }
        }

    // ---- Typed helpers -------------------------------------------------------

    suspend fun chainId(): Long =
        Hex.parseLong(call("eth_chainId", buildJsonArray { }).jsonPrimitive.content)

    suspend fun blockNumber(): Long =
        Hex.parseLong(call("eth_blockNumber", buildJsonArray { }).jsonPrimitive.content)

    suspend fun getBalance(address: String): BigInteger =
        BalanceSanity.requirePlausible(
            Hex.parseQuantity(call("eth_getBalance", buildJsonArray {
                add(JsonPrimitive(address)); add(JsonPrimitive("latest"))
            }).jsonPrimitive.content),
            chain.name,
        )

    suspend fun getTransactionCount(address: String): BigInteger =
        Hex.parseQuantity(call("eth_getTransactionCount", buildJsonArray {
            add(JsonPrimitive(address)); add(JsonPrimitive("latest"))
        }).jsonPrimitive.content)

    /**
     * eth_call; [data] is 0x-prefixed calldata. Returns the raw
     * result hex. [block] is the block tag — "latest" by default
     * (every pre-G29 caller); G29's positions reader pins all of
     * a load's calls to one block so a position is never a mix
     * of two chain states.
     */
    suspend fun ethCall(
        to: String,
        data: String,
        from: String? = null,
        value: BigInteger? = null,
        block: String = "latest",
    ): String =
        call("eth_call", buildJsonArray {
            add(buildJsonObject {
                put("to", to); put("data", data)
                if (from != null) put("from", from)
                if (value != null) put("value", Hex.toQuantity(value))
            })
            add(JsonPrimitive(block))
        }).jsonPrimitive.content

    /**
     * BUGFIX B4b (CORE-034/124): eth_simulateV1 for one call.
     * Throws RpcException when the endpoint does not implement
     * it — the caller classifies (EthSimulate.isUnsupportedError)
     * and falls back to eth_call, the shipped gate.
     */
    suspend fun simulateV1(
        from: String,
        to: String,
        value: BigInteger,
        data: String,
    ): kotlinx.serialization.json.JsonElement =
        call(
            "eth_simulateV1",
            com.bawa.wallet.send.EthSimulate.params(from, to, value, data),
        )

    /** BUGFIX B4b (WB-16/CORE-293): eth_getLogs, bounded by caller. */
    suspend fun getLogs(
        fromBlock: Long,
        toBlock: Long,
        topics: List<String?>,
    ): kotlinx.serialization.json.JsonArray {
        val result = call("eth_getLogs", buildJsonArray {
            add(buildJsonObject {
                put("fromBlock", Hex.toQuantity(BigInteger.valueOf(fromBlock)))
                put("toBlock", Hex.toQuantity(BigInteger.valueOf(toBlock)))
                put("topics", buildJsonArray {
                    topics.forEach { topic ->
                        if (topic == null) {
                            add(kotlinx.serialization.json.JsonNull)
                        } else {
                            add(JsonPrimitive(topic))
                        }
                    }
                })
            })
        })
        return result as? kotlinx.serialization.json.JsonArray
            ?: throw RpcException("eth_getLogs: unreadable result")
    }

    suspend fun estimateGas(from: String, to: String, value: BigInteger, data: String = "0x"): BigInteger =
        Hex.parseQuantity(call("eth_estimateGas", buildJsonArray {
            add(buildJsonObject {
                put("from", from); put("to", to)
                put("value", Hex.toQuantity(value)); put("data", data)
            })
        }).jsonPrimitive.content)

    suspend fun gasPrice(): BigInteger =
        Hex.parseQuantity(call("eth_gasPrice", buildJsonArray { }).jsonPrimitive.content)

    /**
     * eth_feeHistory for EIP-1559 fee tiers (B07). Returns the parsed object.
     * QA2-001: the reward percentiles are the caller's choice — the
     * default stays the single p50 column the home strip's fee band
     * reads (its first-column rule is unchanged); the fee oracle
     * asks for [10, 50, 90] so each tier reads its OWN percentile
     * (before this, tiers NORMAL/FAST read past the one returned
     * column and silently priced their priority at zero).
     */
    suspend fun feeHistory(
        blockCount: Int = 4,
        percentiles: List<Double> = listOf(50.0),
    ): JsonObject =
        call("eth_feeHistory", buildJsonArray {
            add(JsonPrimitive(Hex.toQuantity(BigInteger.valueOf(blockCount.toLong()))))
            add(JsonPrimitive("latest"))
            add(buildJsonArray { percentiles.forEach { add(JsonPrimitive(it)) } })
        }).jsonObject

    suspend fun sendRawTransaction(rawTx: String): String =
        call("eth_sendRawTransaction", buildJsonArray { add(JsonPrimitive(rawTx)) }).jsonPrimitive.content

    /** Returns the receipt object, or null if not yet mined. */
    suspend fun getTransactionReceipt(txHash: String): JsonObject? {
        val result = call("eth_getTransactionReceipt", buildJsonArray { add(JsonPrimitive(txHash)) })
        return if (result is JsonObject) result else null
    }

    /** Returns the transaction object, or null if the node doesn't know it (yet). */
    suspend fun getTransactionByHash(txHash: String): JsonObject? {
        val result = call("eth_getTransactionByHash", buildJsonArray { add(JsonPrimitive(txHash)) })
        return if (result is JsonObject) result else null
    }
}
