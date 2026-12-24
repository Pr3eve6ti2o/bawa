package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R3 (UPSTREAM-DATA Batch 4b): the Tron client — balance,
 * account resources, chain parameters, tip block,
 * broadcast and confirmations. All keyless public
 * endpoints (see [TronEndpoints]); no Upstream endpoint is
 * used anywhere, and no API key exists or is ever
 * embedded.
 *
 * Failover: reads try the primary host first, then the
 * fallback, and take the first HTTP-200 response that
 * parses; a broadcast retries on a TRANSPORT failure only
 * — a parsed node rejection ({"result":false, …}) is the
 * node's definitive answer and is never retried (the
 * Cosmos precedent: a parsed rejection is proof, not a
 * dead host). Every failure mode ends in a throw, which
 * the caller's runCatching turns into an unknown balance /
 * failed send under the AUD-016 discipline — never a
 * fabricated zero or a silent success.
 *
 * TronGrid rate-limits bursts (HTTP 429 / "request credit
 * rate exceeded … suspended for 5 s", seen live 9 Dec
 * 2026): a rate-limited read is a transport failure for
 * failover purposes, and the app's one-call-per-refresh
 * discipline keeps it rare.
 */
class TronService {

    /** The native balance in sun (see [TronParses.parseTrongridBalance]). */
    suspend fun balanceSun(address: String): BigInteger {
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${TronEndpoints.TRONGRID}/v1/accounts/$address"),
            ).jsonObject
            return TronParses.parseTrongridBalance(root)
        }.onFailure { lastError = it }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${TronEndpoints.TRONSCAN_API}/api/account?address=$address"),
            ).jsonObject
            return TronParses.parseTronscanBalance(root)
        }.onFailure { lastError = it }
        throw IllegalStateException("Tron balance unreachable at 2 host(s)", lastError)
    }

    /** Whether [address] has an on-chain account (a transfer to it creates none). */
    suspend fun accountExists(address: String): Boolean {
        // Trongrid v1 accounts answers an empty data array
        // for an address that has never been used — the
        // clean existence signal (getaccount answers a bare
        // error object for the same case, which the balance
        // parse would have to special-case).
        return runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${TronEndpoints.TRONGRID}/v1/accounts/$address"),
            ).jsonObject
            TronParses.parseTrongridExists(root)
        }.getOrElse {
            // A failed existence read is unknown, not
            // "does not exist": the caller treats it as an
            // existing account (no creation fee is assumed
            // without evidence — the node's rejection is the
            // backstop if the fee was under-read).
            true
        }
    }

    /** The sender's bandwidth position (free + staked remaining). */
    suspend fun bandwidth(address: String): TronFees.Bandwidth {
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson(
                    "${TronEndpoints.TRONSTACK}/wallet/getaccountresource",
                    """{"address":"$address","visible":true}""",
                ),
            ).jsonObject
            return TronParses.parseAccountResource(root)
        }.onFailure { lastError = it }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson(
                    "${TronEndpoints.TRONGRID}/wallet/getaccountresource",
                    """{"address":"$address","visible":true}""",
                ),
            ).jsonObject
            return TronParses.parseAccountResource(root)
        }.onFailure { lastError = it }
        throw IllegalStateException("Tron account resource unreachable at 2 host(s)", lastError)
    }

    /** The live chain parameters (fee rates); the documented
     *  fallbacks ([TronFees.ChainParameters]) when the read
     *  fails — the rates are governance-set and have been
     *  stable for 5+ years. */
    suspend fun chainParameters(): TronFees.ChainParameters {
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TronEndpoints.TRONSTACK}/wallet/getchainparameters", "{}"),
            ).jsonObject
            return TronParses.parseChainParameters(root)
        }.onFailure { lastError = it }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TronEndpoints.TRONGRID}/wallet/getchainparameters", "{}"),
            ).jsonObject
            return TronParses.parseChainParameters(root)
        }.onFailure { lastError = it }
        return TronFees.ChainParameters()
    }

    /** The tip block (number + header) a send builds its reference from. */
    suspend fun nowBlock(): TronBlock {
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TronEndpoints.TRONSTACK}/wallet/getnowblock", "{}"),
            ).jsonObject
            return TronParses.parseNowBlock(root)
        }.onFailure { lastError = it }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TronEndpoints.TRONGRID}/wallet/getnowblock", "{}"),
            ).jsonObject
            return TronParses.parseNowBlock(root)
        }.onFailure { lastError = it }
        throw IllegalStateException("Tron tip block unreachable at 2 host(s)", lastError)
    }

    /**
     * Broadcasts a signed transaction (the JSON the signer
     * produced); returns the transaction id. Throws with
     * the node's message when the node rejects the
     * transaction — that rejection is the caller's proof the
     * endpoint is live, and the wording is the node's own.
     */
    suspend fun broadcast(signedJson: String, expectedTxId: String): String {
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TronEndpoints.TRONSTACK}/wallet/broadcasttransaction", signedJson),
            ).jsonObject
            return TronParses.parseBroadcast(root, expectedTxId)
        }.onFailure { e ->
            // A parsed node rejection is definitive — never
            // failed over (the second host would answer the
            // same way, and a second broadcast of the same
            // signed transaction is a duplicate submission).
            if (e is IllegalStateException && e.message?.startsWith("Tron broadcast rejected") == true) throw e
            lastError = e
        }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TronEndpoints.TRONGRID}/wallet/broadcasttransaction", signedJson),
            ).jsonObject
            return TronParses.parseBroadcast(root, expectedTxId)
        }.onFailure { lastError = it }
        throw IllegalStateException("Tron broadcast unreachable at 2 host(s)", lastError)
    }

    /** One transaction's on-chain info, or null when the node has no record of it yet. */
    suspend fun txInfo(txId: String): TronTxInfo? = runCatching {
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson(
                "${TronEndpoints.TRONSTACK}/wallet/gettransactioninfobyid",
                """{"value":"$txId"}""",
            ),
        ).jsonObject
        TronParses.parseTxInfo(root)
    }.getOrElse {
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson(
                    "${TronEndpoints.TRONGRID}/wallet/gettransactioninfobyid",
                    """{"value":"$txId"}""",
                ),
            ).jsonObject
            TronParses.parseTxInfo(root)
        }.getOrNull()
    }

    /**
     * Confirmations for a broadcast transaction: tip minus
     * inclusion block plus one. Null whenever the count
     * cannot be derived (the PR-6 rule — no line, never a
     * guessed figure).
     */
    suspend fun confirmations(txId: String): Long? {
        val info = txInfo(txId) ?: return null
        if (info.blockNumber <= 0L) return null
        val tip = runCatching { nowBlock().number }.getOrNull() ?: return null
        return (tip - info.blockNumber + 1).coerceAtLeast(0L)
    }
}

/** The tip block a Tron send references. */
data class TronBlock(
    /** The block id (hex, SHA-256 of the header's raw_data). */
    val blockIdHex: String,
    val number: Long,
    val timestampMs: Long,
    val txTrieRootHex: String,
    val parentHashHex: String,
    val witnessAddressHex: String,
    val version: Int,
)

/** One transaction's inclusion state on Tron. */
data class TronTxInfo(
    val txId: String,
    val blockNumber: Long,
    val blockTimestampMs: Long,
    /** The bandwidth the transaction consumed (0 when the node has not reported it). */
    val netUsage: Long,
)

/**
 * The pure parses behind [TronService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4b-ton-tron.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown, never
 * zero) except the absent-account cases, where an empty
 * data array / empty object IS the attestation that the
 * account holds nothing.
 */
object TronParses {

    private fun jsonLong(value: kotlinx.serialization.json.JsonElement?): Long? =
        value?.jsonPrimitive?.content?.toLongOrNull()

    private fun jsonBigInteger(value: kotlinx.serialization.json.JsonElement?): BigInteger? =
        value?.jsonPrimitive?.content?.toBigIntegerOrNull()

    /** Trongrid v1 accounts: {"data":[{"balance":<sun>,…}],"success":true}. */
    fun parseTrongridBalance(root: JsonObject): BigInteger {
        val data = root["data"]?.jsonArray
            ?: throw IllegalStateException("Trongrid accounts carried no data array")
        val first = data.firstOrNull()?.jsonObject
            ?: return BigInteger.ZERO // no account yet: zero balance, honestly
        return jsonBigInteger(first["balance"])
            ?: throw IllegalStateException("Trongrid account carried no balance")
    }

    /** Whether Trongrid v1 accounts lists an account for the address. */
    fun parseTrongridExists(root: JsonObject): Boolean {
        val data = root["data"]?.jsonArray
            ?: throw IllegalStateException("Trongrid accounts carried no data array")
        return data.isNotEmpty()
    }

    /** TronScan /api/account: {"balance":"<sun>",…} (empty object when the account does not exist). */
    fun parseTronscanBalance(root: JsonObject): BigInteger {
        val balance = root["balance"] ?: return BigInteger.ZERO
        return jsonBigInteger(balance)
            ?: throw IllegalStateException("TronScan account carried an unparseable balance")
    }

    /**
     * getaccountresource:
     * {"freeNetUsed":…,"freeNetLimit":…,"NetLimit":…,"NetUsed":…}.
     * NetLimit/NetUsed are absent for an account with no
     * stake — they read as 0, not unknown (the account has
     * no staked bandwidth to report).
     */
    fun parseAccountResource(root: JsonObject): TronFees.Bandwidth {
        val freeUsed = jsonLong(root["freeNetUsed"])
            ?: throw IllegalStateException("Tron account resource carried no freeNetUsed")
        val freeLimit = jsonLong(root["freeNetLimit"])
            ?: throw IllegalStateException("Tron account resource carried no freeNetLimit")
        val netLimit = jsonLong(root["NetLimit"]) ?: 0L
        val netUsed = jsonLong(root["NetUsed"]) ?: 0L
        return TronFees.Bandwidth(
            freeRemaining = (freeLimit - freeUsed).coerceAtLeast(0L),
            stakedRemaining = (netLimit - netUsed).coerceAtLeast(0L),
        )
    }

    /**
     * getchainparameters:
     * {"chainParameter":[{"key":"getTransactionFee","value":1000},…]}.
     * A missing key falls back to the documented value for
     * that rate (the parameters are governance-set and the
     * documented values are the live ones).
     */
    fun parseChainParameters(root: JsonObject): TronFees.ChainParameters {
        val params = root["chainParameter"]?.jsonArray
            ?: throw IllegalStateException("Tron chain parameters carried no chainParameter array")
        val byKey = mutableMapOf<String, Long>()
        for (el in params) {
            val obj = runCatching { el.jsonObject }.getOrNull() ?: continue
            val key = obj["key"]?.jsonPrimitive?.content ?: continue
            val value = jsonLong(obj["value"]) ?: continue
            byKey[key] = value
        }
        val defaults = TronFees.ChainParameters()
        return TronFees.ChainParameters(
            transactionFeeSunPerUnit = byKey["getTransactionFee"] ?: defaults.transactionFeeSunPerUnit,
            freeNetLimit = byKey["getFreeNetLimit"] ?: defaults.freeNetLimit,
            createNewAccountFeeSun = byKey["getCreateNewAccountFeeInSystemContract"] ?: defaults.createNewAccountFeeSun,
            createAccountFeeSun = byKey["getCreateAccountFee"] ?: defaults.createAccountFeeSun,
        )
    }

    /**
     * getnowblock:
     * {"blockID":"<hex>","block_header":{"raw_data":{"number":…,"timestamp":…,"txTrieRoot":"<hex>","parentHash":"<hex>","witness_address":"<hex>","version":…}}}.
     */
    fun parseNowBlock(root: JsonObject): TronBlock {
        val blockId = root["blockID"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Tron nowblock carried no blockID")
        val raw = root["block_header"]?.jsonObject?.get("raw_data")?.jsonObject
            ?: throw IllegalStateException("Tron nowblock carried no block_header.raw_data")
        val number = jsonLong(raw["number"])
            ?: throw IllegalStateException("Tron nowblock carried no number")
        val timestamp = jsonLong(raw["timestamp"])
            ?: throw IllegalStateException("Tron nowblock carried no timestamp")
        val txTrieRoot = raw["txTrieRoot"]?.jsonPrimitive?.content ?: ""
        val parentHash = raw["parentHash"]?.jsonPrimitive?.content ?: ""
        val witness = raw["witness_address"]?.jsonPrimitive?.content ?: ""
        val version = jsonLong(raw["version"])?.toInt() ?: 0
        return TronBlock(
            blockIdHex = blockId,
            number = number,
            timestampMs = timestamp,
            txTrieRootHex = txTrieRoot,
            parentHashHex = parentHash,
            witnessAddressHex = witness,
            version = version,
        )
    }

    /**
     * broadcasttransaction: {"result":true,"txid":"<hex>"}
     * on acceptance; {"result":false,"code":"…","message":"…"}
     * on a node rejection. The returned txid must equal the
     * signer's id — a mismatch is a hard failure.
     */
    /**
     * broadcasttransaction. Success:
     * {"result":true,"txid":"<hex>"}. Rejections come in
     * two shapes, BOTH without a usable "result" (live,
     * 9 Dec 2026): a malformed body answers
     * {"Error":"class java.lang.NullPointerException : null"};
     * a well-formed but unacceptable transaction answers
     * {"code":"TRANSACTION_EXPIRATION_ERROR","message":"<hex>",
     * "txid":"…"} — the message is hex-encoded
     * ("5472616e…" = "Transaction expired"). Both are
     * definitive node rejections, never transport failures:
     * the earlier revision required "result" and misread
     * every rejection as a dead host (the instrumented
     * broadcast-attempt test caught it).
     */
    fun parseBroadcast(root: JsonObject, expectedTxId: String): String {
        root["Error"]?.jsonPrimitive?.content?.let {
            throw IllegalStateException("Tron broadcast rejected: $it")
        }
        root["code"]?.jsonPrimitive?.content?.let { code ->
            val raw = root["message"]?.jsonPrimitive?.content
            val message = raw?.let { decodeHexMessage(it) }
                ?: "node rejected the transaction"
            throw IllegalStateException("Tron broadcast rejected: $code: $message")
        }
        val result = root["result"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Tron broadcast carried no result")
        if (result != "true") {
            val message = root["message"]?.jsonPrimitive?.content
                ?: "node rejected the transaction"
            throw IllegalStateException("Tron broadcast rejected: $message")
        }
        val txId = root["txid"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Tron broadcast carried no txid")
        check(txId.lowercase() == expectedTxId.lowercase()) {
            "Tron node reported txid $txId, signer computed $expectedTxId"
        }
        return txId.lowercase()
    }

    /**
     * The node hex-encodes broadcast messages
     * ("5472616e…" = "Transaction expired"). Decodes when
     * the whole string is even-length hex reading as
     * printable ASCII; otherwise returns the raw string.
     */
    private fun decodeHexMessage(raw: String): String {
        if (raw.isEmpty() || raw.length % 2 != 0) return raw
        if (!raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return raw
        val bytes = ByteArray(raw.length / 2) {
            raw.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
        val text = bytes.toString(Charsets.UTF_8)
        return if (text.all { it.code in 32..126 }) text else raw
    }

    /**
     * gettransactioninfobyid:
     * {"id":"<hex>","blockNumber":…,"blockTimeStamp":…,"net_usage":…}.
     * An empty object (or one without an id) means the node
     * has no record of the transaction yet — null, not an
     * error.
     */
    fun parseTxInfo(root: JsonObject): TronTxInfo? {
        val id = root["id"]?.jsonPrimitive?.content ?: return null
        val blockNumber = jsonLong(root["blockNumber"]) ?: return null
        val blockTimestamp = jsonLong(root["blockTimeStamp"]) ?: 0L
        val netUsage = jsonLong(root["net_usage"]) ?: 0L
        return TronTxInfo(
            txId = id.lowercase(),
            blockNumber = blockNumber,
            blockTimestampMs = blockTimestamp,
            netUsage = netUsage,
        )
    }
}
