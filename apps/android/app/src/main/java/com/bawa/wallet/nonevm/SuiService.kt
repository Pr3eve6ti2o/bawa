package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigInteger

/**
 * R4 (UPSTREAM-DATA Batch 4c): the Sui client — balance, Coin
 * objects, epoch/gas price, broadcast and confirmations,
 * all over the Foundation's public GraphQL service (see
 * [SuiEndpoints]). No Upstream endpoint is used anywhere, and
 * no API key exists or is ever embedded.
 *
 * Failover: none exists — a single verified host (see
 * SuiChains). Every failure mode ends in a throw, which
 * the caller's runCatching turns into an unknown balance
 * / failed send under the AUD-016 discipline — never a
 * fabricated zero or a silent success. A GraphQL `errors`
 * array is a DEFINITIVE answer (the service understood
 * the query and refused it), never a transport failure to
 * retry: it is thrown at once with the service's own
 * wording.
 *
 * Broadcast: the executeTransaction mutation takes the
 * signed BCS bytes + the base64 signature. The mutation
 * returns no digest (probed — `digest` is not a field of
 * ExecutionResult), so the caller passes the digest the
 * signer computed ([SuiAddress.txDigest]) and this
 * returns it once the effects report SUCCESS — the same
 * shape as TonService returning the signer's message hash
 * after the node confirms it.
 */
class SuiService {

    /** The native balance in MIST (see [SuiParses.parseBalance]). */
    suspend fun balanceMist(address: String): BigInteger =
        try {
            val data = graphql(
                """{ address(address: "$address") { balance(coinType: "${SuiChains.SUI_COIN_TYPE}") { coinBalance } } }""",
            )
            SuiParses.parseBalance(data)
        } catch (e: Exception) {
            // RECHECK F2: second keyless host (suiet
            // JSON-RPC) when GraphQL cannot answer. A read
            // fallback can only repeat the same question.
            if (e is kotlinx.coroutines.CancellationException) throw e
            SuiParses.parseRpcBalance(
                rpc("suix_getBalance", "[\"$address\",\"${SuiChains.SUI_COIN_TYPE}\"]"),
            )
        }

    /** The account's SUI Coin objects (the PaySui inputs), oldest first as returned. */
    suspend fun coins(address: String): List<SuiCoinRef> =
        try {
            val data = graphql(
                """{ address(address: "$address") { objects(first: ${SuiChains.MAX_INPUT_COINS}, filter: { type: "0x2::coin::Coin<${SuiChains.SUI_COIN_TYPE}>" }) { nodes { address version digest } } } }""",
            )
            SuiParses.parseCoins(data)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            SuiParses.parseRpcCoins(
                rpc(
                    "suix_getCoins",
                    "[\"$address\",\"${SuiChains.SUI_COIN_TYPE}\",null,${SuiChains.MAX_INPUT_COINS}]",
                ),
            )
        }

    /** The current epoch id + reference gas price (MIST per gas unit). */
    suspend fun epoch(): SuiEpoch {
        val data = graphql("{ epoch { epochId referenceGasPrice } }")
        return SuiParses.parseEpoch(data)
    }

    /**
     * Broadcasts a signed transaction (base64 BCS bytes +
     * base64 signature); returns [expectedDigest] once the
     * effects report SUCCESS. Throws with the service's own
     * wording when the mutation rejects the transaction —
     * that rejection is the caller's proof the endpoint is
     * live, and the wording is the service's own.
     */
    suspend fun broadcast(
        txBytesBase64: String,
        signatureBase64: String,
        expectedDigest: String,
    ): String {
        try {
            val data = graphql(
                """mutation { executeTransaction(transactionDataBcs: "$txBytesBase64", signatures: ["$signatureBase64"]) { effects { status } } }""",
            )
            SuiParses.parseExecute(data)
            return expectedDigest
        } catch (e: GraphQlRejection) {
            // Definitive refusal — never retried on the
            // fallback (the Cosmos broadcast rule).
            throw e
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Transport failure only: the same signed bytes
            // go to the fallback host. If the primary did
            // execute and only the answer was lost, the
            // fallback sees the same transaction digest —
            // it cannot double-spend.
            val result = rpc(
                "sui_executeTransactionBlock",
                "[\"$txBytesBase64\",[\"$signatureBase64\"]," +
                    "{\"showEffects\":true},\"WaitForLocalExecution\"]",
            )
            SuiParses.parseRpcExecute(result)
            return expectedDigest
        }
    }

    /** One transaction's on-chain status, or null when the service has no record of it yet. */
    suspend fun txStatus(digest: String): SuiTxStatus? = runCatching {
        val data = graphql(
            """{ transaction(digest: "$digest") { digest effects { status checkpoint { sequenceNumber } } } }""",
        )
        SuiParses.parseTxStatus(data)
    }.getOrNull()

    /** The latest checkpoint sequence number. */
    suspend fun tipCheckpoint(): Long =
        try {
            val data = graphql("{ checkpoint { sequenceNumber } }")
            SuiParses.parseCheckpoint(data)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            SuiParses.parseRpcCheckpoint(
                rpc("sui_getLatestCheckpointSequenceNumber", "[]"),
            )
        }

    /**
     * Confirmations for a broadcast transaction: latest
     * checkpoint minus inclusion checkpoint plus one. Null
     * whenever the count cannot be derived (an unreadable
     * status, a tx with no inclusion checkpoint, an
     * unreadable tip) — the caller renders no line, never
     * a guessed figure (the PR-6 rule the Cosmos
     * confirmations already follow).
     */
    suspend fun confirmations(digest: String): Long? {
        val status = txStatus(digest) ?: return null
        val tip = runCatching { tipCheckpoint() }.getOrNull() ?: return null
        return (tip - status.checkpointSequence + 1).coerceAtLeast(0L)
    }

    /**
     * One GraphQL POST. Returns the `data` object. A
     * non-empty `errors` array throws with the service's
     * first error message — a definitive refusal, never a
     * retryable transport failure.
     */
    private suspend fun graphql(query: String): JsonObject {
        val body = buildJsonObject { put("query", query) }.toString()
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson(SuiEndpoints.GRAPHQL, body),
        ).jsonObject
        val errors = root["errors"]?.jsonArray
        if (errors != null && errors.isNotEmpty()) {
            val first = runCatching { errors[0].jsonObject }.getOrNull()
            val message = first?.get("message")?.jsonPrimitive?.content
                ?: "Sui GraphQL rejected the query"
            throw GraphQlRejection("Sui GraphQL rejected: $message")
        }
        return root["data"]?.jsonObject
            ?: throw IllegalStateException("Sui GraphQL response carried no data")
    }

    /** A definitive GraphQL refusal (never a transport failure). */
    class GraphQlRejection(message: String) : IllegalStateException(message)

    /**
     * RECHECK F2: one JSON-RPC call to the fallback host.
     * Returns the `result` element; an `error` member
     * throws with the node's own wording.
     */
    private suspend fun rpc(
        method: String,
        paramsJson: String,
    ): kotlinx.serialization.json.JsonElement {
        val body = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"$method\"," +
            "\"params\":$paramsJson}"
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson(SuiEndpoints.JSON_RPC_FALLBACK, body),
        ).jsonObject
        root["error"]?.let { error ->
            if (error.toString() != "null") {
                val message = runCatching {
                    error.jsonObject["message"]?.jsonPrimitive?.content
                }.getOrNull() ?: error.toString()
                throw IllegalStateException("Sui fallback RPC rejected: $message")
            }
        }
        return root["result"]
            ?: throw IllegalStateException("Sui fallback RPC response carried no result")
    }
}

/** One SUI Coin object, as a PaySui input needs it. */
data class SuiCoinRef(
    val objectId: String,
    val version: Long,
    /** The base58 object digest (the form the proto's ObjectRef carries). */
    val digest: String,
)

/** The current epoch + reference gas price. */
data class SuiEpoch(val epochId: Long, val referenceGasPrice: Long)

/** One transaction's inclusion state on Sui. */
data class SuiTxStatus(
    val digest: String,
    val status: String,
    val checkpointSequence: Long,
)

/**
 * The pure parses behind [SuiService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4c-sui-aptos.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown, never
 * zero) except [parseTxStatus]'s absent-transaction case,
 * where a null `transaction` IS the attestation that the
 * service has no record of the digest yet.
 */
object SuiParses {

    /** The SUI balance from an address balance query (coinBalance is a decimal string). */
    fun parseBalance(data: JsonObject): BigInteger {
        val balance = data["address"]?.jsonObject
            ?.get("balance")?.jsonObject
            ?: throw IllegalStateException("Sui balance response carried no balance")
        return balance["coinBalance"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("Sui balance carried no coinBalance")
    }

    /** The SUI Coin objects from an address objects query. */
    fun parseCoins(data: JsonObject): List<SuiCoinRef> {
        val nodes = data["address"]?.jsonObject
            ?.get("objects")?.jsonObject
            ?.get("nodes")?.jsonArray
            ?: throw IllegalStateException("Sui coins response carried no objects nodes")
        return nodes.map { el ->
            val obj = runCatching { el.jsonObject }.getOrNull()
                ?: throw IllegalStateException("Sui coins response carried a non-object node")
            val objectId = obj["address"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Sui coin carried no address")
            val version = obj["version"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: throw IllegalStateException("Sui coin carried no version")
            val digest = obj["digest"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Sui coin carried no digest")
            SuiCoinRef(objectId = objectId, version = version, digest = digest)
        }
    }

    /** The epoch id + reference gas price from an epoch query. */
    fun parseEpoch(data: JsonObject): SuiEpoch {
        val epoch = data["epoch"]?.jsonObject
            ?: throw IllegalStateException("Sui epoch response carried no epoch")
        val epochId = epoch["epochId"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Sui epoch carried no epochId")
        val gasPrice = epoch["referenceGasPrice"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Sui epoch carried no referenceGasPrice")
        return SuiEpoch(epochId = epochId, referenceGasPrice = gasPrice)
    }

    /**
     * The broadcast outcome from an executeTransaction
     * mutation. The effects status must be SUCCESS — any
     * other status throws with the status itself (the
     * service's own verdict on the transaction).
     */
    fun parseExecute(data: JsonObject) {
        val effects = data["executeTransaction"]?.jsonObject
            ?.get("effects")?.jsonObject
            ?: throw IllegalStateException("Sui executeTransaction carried no effects")
        val status = effects["status"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Sui executeTransaction effects carried no status")
        if (status != "SUCCESS") {
            throw IllegalStateException("Sui broadcast rejected: effects status $status")
        }
    }

    /** The inclusion state from a transaction query; null when the service has no record yet. */
    fun parseTxStatus(data: JsonObject): SuiTxStatus? {
        val tx = data["transaction"]?.let {
            if (it.toString() == "null") null else runCatching { it.jsonObject }.getOrNull()
        } ?: return null
        val digest = tx["digest"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Sui transaction carried no digest")
        val effects = tx["effects"]?.jsonObject
            ?: throw IllegalStateException("Sui transaction carried no effects")
        val status = effects["status"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Sui transaction effects carried no status")
        val checkpoint = effects["checkpoint"]?.jsonObject
            ?.get("sequenceNumber")?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Sui transaction effects carried no checkpoint sequence")
        return SuiTxStatus(digest = digest, status = status, checkpointSequence = checkpoint)
    }

    // ---------- RECHECK F2: fallback JSON-RPC parses ----------

    /** suix_getBalance result: { totalBalance: "<mist>" }. */
    fun parseRpcBalance(result: kotlinx.serialization.json.JsonElement): BigInteger {
        val obj = runCatching { result.jsonObject }.getOrNull()
            ?: throw IllegalStateException("Sui fallback balance carried no object")
        return obj["totalBalance"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("Sui fallback balance carried no totalBalance")
    }

    /** suix_getCoins result: { data: [{ coinObjectId, version, digest }] }. */
    fun parseRpcCoins(
        result: kotlinx.serialization.json.JsonElement,
    ): List<SuiCoinRef> {
        val obj = runCatching { result.jsonObject }.getOrNull()
            ?: throw IllegalStateException("Sui fallback coins carried no object")
        val data = obj["data"]?.jsonArray
            ?: throw IllegalStateException("Sui fallback coins carried no data")
        return data.map { el ->
            val coin = runCatching { el.jsonObject }.getOrNull()
                ?: throw IllegalStateException("Sui fallback coin carried no object")
            SuiCoinRef(
                objectId = coin["coinObjectId"]?.jsonPrimitive?.content
                    ?: throw IllegalStateException("Sui fallback coin carried no id"),
                version = coin["version"]?.jsonPrimitive?.content?.toLongOrNull()
                    ?: throw IllegalStateException("Sui fallback coin carried no version"),
                digest = coin["digest"]?.jsonPrimitive?.content
                    ?: throw IllegalStateException("Sui fallback coin carried no digest"),
            )
        }
    }

    /** sui_getLatestCheckpointSequenceNumber result: "<sequence>". */
    fun parseRpcCheckpoint(result: kotlinx.serialization.json.JsonElement): Long =
        result.jsonPrimitive.content.toLongOrNull()
            ?: throw IllegalStateException("Sui fallback checkpoint carried no sequence")

    /** sui_executeTransactionBlock result: effects.status.status must be success. */
    fun parseRpcExecute(result: kotlinx.serialization.json.JsonElement) {
        val status = runCatching {
            result.jsonObject["effects"]?.jsonObject
                ?.get("status")?.jsonObject
                ?.get("status")?.jsonPrimitive?.content
        }.getOrNull()
            ?: throw IllegalStateException("Sui fallback execute carried no effects status")
        if (!status.equals("success", ignoreCase = true)) {
            throw IllegalStateException("Sui broadcast rejected: effects status $status")
        }
    }

    /** The latest checkpoint sequence from a checkpoint query. */
    fun parseCheckpoint(data: JsonObject): Long {
        return data["checkpoint"]?.jsonObject
            ?.get("sequenceNumber")?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Sui checkpoint response carried no sequenceNumber")
    }
}
