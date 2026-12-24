package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R6 (UPSTREAM-DATA Batch 4d): the NEAR client — account,
 * access key (nonce), gas price, broadcast and
 * confirmations, all over the public NEAR JSON-RPC API
 * (see [NearEndpoints]). No Upstream endpoint is used
 * anywhere, and no API key exists or is ever embedded.
 *
 * Failover: reads try the primary RPC first, then the
 * archival RPC, and take the first HTTP-200 response
 * that parses; a broadcast retries on a TRANSPORT
 * failure only — a parsed node rejection (a broadcast
 * Failure status, or an RPC error) is the node's
 * definitive answer and is never retried (the Cosmos
 * precedent: a parsed rejection is proof, not a dead
 * host). Every failure mode ends in a throw, which the
 * caller's runCatching turns into an unknown balance /
 * failed send under the AUD-016 discipline — never a
 * fabricated zero or a silent success.
 *
 * The absent-account discipline (probed live 9 Dec
 * 2026): the RPC answers an unknown account with
 * HTTP 200 + error code -32000 and data "… does not
 * exist …" — the node's attestation that the account
 * holds 0 NEAR. Exactly that shape maps to the absent
 * value; every other failure throws.
 *
 * Broadcast uses broadcast_tx_commit, not async: the
 * commit call waits for execution and returns the
 * outcome, so an insufficient-balance transfer comes
 * back as a Failure with the node's own wording
 * (LackBalanceForState) instead of a hash that hides
 * the failure until a later lookup.
 */
class NearService {

    /** The account (balance in yoctoNEAR + whether it exists on-chain). */
    suspend fun viewAccount(accountId: String): NearAccount {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"query","params":{"request_type":"view_account","account_id":"$accountId","finality":"final"}}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseViewAccount(root)
            }.onFailure { e ->
                if (isUnknownAccount(e)) return NearAccount(amountYocto = BigInteger.ZERO, exists = false)
                lastError = e
            }
        }
        throw IllegalStateException("NEAR account unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The access key for [publicKeyBase58] (nonce + block height + block hash). */
    suspend fun viewAccessKey(accountId: String, publicKeyBase58: String): NearAccessKey {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"query","params":{"request_type":"view_access_key","account_id":"$accountId","public_key":"ed25519:$publicKeyBase58","finality":"final"}}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseViewAccessKey(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("NEAR access key unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Every access key on [accountId] (public key + nonce
     * + permission). The instrumented sign test uses the
     * first listed key's nonce: the public test account's
     * implicit key was replaced by a third party (live
     * probe 9 Dec 2026), so OUR key is not on it and
     * viewAccessKey for our key throws a node rejection.
     * Production send still uses viewAccessKey for the
     * user's own key — a real user's key IS on their
     * account.
     */
    suspend fun viewAccessKeyList(accountId: String): List<NearListedKey> {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"query","params":{"request_type":"view_access_key_list","account_id":"$accountId","finality":"final"}}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseViewAccessKeyList(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("NEAR access key list unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The live gas price in yoctoNEAR per gas unit. */
    suspend fun gasPrice(): BigInteger {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"gas_price","params":[null]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseGasPrice(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("NEAR gas price unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The latest block height. */
    suspend fun latestBlockHeight(): Long {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"status","params":[]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseLatestBlockHeight(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("NEAR status unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Broadcasts a signed transaction (base64 Borsh) with
     * broadcast_tx_commit; returns the transaction hash.
     * Throws with the node's own wording when the node
     * rejects the transaction — that rejection is the
     * caller's proof the endpoint is live, and the
     * wording is the node's own.
     */
    suspend fun broadcast(signedTxBase64: String): String {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"broadcast_tx_commit","params":["$signedTxBase64"]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseBroadcast(root)
            }.onFailure { e ->
                // A parsed node rejection is definitive —
                // never failed over to the second host (it
                // would answer the same way, and a second
                // broadcast of the same signed transaction
                // is a duplicate submission, not a retry).
                rejection(e)?.let { throw it }
                lastError = e
            }
        }
        throw IllegalStateException("NEAR broadcast unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** One transaction's outcome, or null when the RPC has no record of it yet. */
    suspend fun txStatus(hash: String, senderId: String): NearTxStatus? {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"tx","params":{"tx_hash":"$hash","sender_account_id":"$senderId","wait_until":"FINAL"}}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseTxStatus(root)
            }.onFailure { e ->
                if (isUnknownTx(e)) return null
                lastError = e
            }
        }
        throw IllegalStateException("NEAR tx lookup unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The block height of a block hash, or null when the RPC has no record of it. */
    suspend fun blockHeight(blockHash: String): Long? {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"block","params":{"block_id":"$blockHash"}}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return NearParses.parseBlockHeight(root)
            }.onFailure { lastError = it }
        }
        return null
    }

    /** The latest final block's hash (32 bytes, decoded from base58). */
    suspend fun latestBlockHash(): ByteArray {
        var lastError: Throwable? = null
        for (base in NearEndpoints.HOSTS) {
            runCatching {
                val body = """{"jsonrpc":"2.0","id":"wallet","method":"block","params":{"finality":"final"}}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                val hash = NearParses.parseBlockHash(root)
                val bytes = com.bawa.wallet.nonevm.Base58.decode(hash)
                require(bytes.size == 32) { "NEAR block hash must be 32 bytes" }
                return bytes
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("NEAR block unreachable at ${NearEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Confirmations for a broadcast transaction: the
     * latest block height minus the transaction's block
     * height plus one. Null whenever the count cannot
     * be derived — the caller renders no line, never a
     * guessed figure (the PR-6 rule).
     */
    suspend fun confirmations(hash: String, senderId: String): Long? {
        val status = txStatus(hash, senderId) ?: return null
        if (!status.success) return null
        val txHeight = status.blockHash?.let { blockHeight(it) } ?: return null
        val tip = runCatching { latestBlockHeight() }.getOrNull() ?: return null
        return (tip - txHeight + 1).coerceAtLeast(0L)
    }

    /** True when [e] is the RPC's "account does not exist" answer. */
    private fun isUnknownAccount(e: Throwable): Boolean =
        (e.message ?: "").contains("does not exist")

    /** True when [e] is the RPC's "transaction not found" answer. */
    private fun isUnknownTx(e: Throwable): Boolean =
        (e.message ?: "").contains("UNKNOWN_TRANSACTION")

    /**
     * The node rejection hidden inside a throw from a
     * broadcast attempt (a Failure status, or an RPC
     * error), or null when the throw is not that shape.
     */
    private fun rejection(e: Throwable): IllegalStateException? {
        val message = e.message ?: return null
        // Both parsed shapes are definitive node
        // rejections: a Failure status ("NEAR broadcast
        // rejected …") and a JSON-RPC error envelope
        // ("NEAR RPC error (…) …", e.g. an access-key
        // rejection for broadcast_tx_commit). The RPC
        // error shape was originally treated as a
        // transport failure, so a rejected broadcast was
        // re-submitted to the second host and surfaced
        // as "unreachable" — fixed in the B4d
        // reconciliation (10 Dec 2026).
        return if (message.startsWith("NEAR broadcast rejected") ||
            message.startsWith("NEAR RPC error")
        ) {
            IllegalStateException(message)
        } else {
            null
        }
    }
}

/** The on-chain NEAR account. */
data class NearAccount(val amountYocto: BigInteger, val exists: Boolean)

/** One NEAR access key (the signing nonce lives here). */
data class NearAccessKey(val nonce: Long, val blockHeight: Long, val blockHash: String)

/** One entry of a view_access_key_list read. */
data class NearListedKey(val publicKey: String, val nonce: Long, val permission: String)

/** One transaction's outcome on NEAR. */
data class NearTxStatus(val success: Boolean, val blockHash: String?)

/**
 * The pure parses behind [NearService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4d-singles.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown,
 * never zero) except the not-found cases, where the
 * node's answer IS the attestation.
 */
object NearParses {

    /** Throws with the RPC error's wording when the envelope carries one. */
    private fun throwOnRpcError(root: JsonObject) {
        val error = root["error"]?.jsonObject ?: return
        val code = error["code"]?.jsonPrimitive?.content ?: "?"
        val message = error["message"]?.jsonPrimitive?.content ?: ""
        // "data" is a string for some errors and a JSON
        // object for others (e.g. an unknown access key
        // carries a structured data object) — read it as
        // text either way instead of assuming a primitive.
        val dataElement = error["data"]
        val data = when (dataElement) {
            is JsonPrimitive -> dataElement.content
            null -> ""
            else -> dataElement.toString()
        }
        throw IllegalStateException("NEAR RPC error ($code): $message $data".trim())
    }

    /** The balance from a view_account read (amount is a decimal yocto string). */
    fun parseViewAccount(root: JsonObject): NearAccount {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("NEAR view_account carried no result")
        val amount = result["amount"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("NEAR view_account carried no amount")
        return NearAccount(amountYocto = amount, exists = true)
    }

    /** The nonce + block from a view_access_key read. */
    fun parseViewAccessKey(root: JsonObject): NearAccessKey {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("NEAR view_access_key carried no result")
        // A missing key is reported inside result as an
        // error object (HTTP 200, no nonce) — surface its
        // wording instead of the generic "no nonce".
        // Found live 9 Dec 2026: the public test account's
        // implicit access key was replaced by a third
        // party, so OUR key is not on the account.
        result["error"]?.jsonObject?.let { err ->
            val name = err["name"]?.jsonPrimitive?.content ?: "?"
            val cause = err["cause"]?.jsonObject?.get("name")?.jsonPrimitive?.content ?: ""
            val info = err["info"]?.jsonObject?.get("error_message")?.jsonPrimitive?.content ?: ""
            throw IllegalStateException("NEAR view_access_key rejected ($name $cause): $info".trim())
        }
        val nonce = result["nonce"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("NEAR view_access_key carried no nonce")
        val blockHeight = result["block_height"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("NEAR view_access_key carried no block_height")
        val blockHash = result["block_hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("NEAR view_access_key carried no block_hash")
        return NearAccessKey(nonce = nonce, blockHeight = blockHeight, blockHash = blockHash)
    }

    /** Every access key on the account, from a view_access_key_list read. */
    fun parseViewAccessKeyList(root: JsonObject): List<NearListedKey> {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("NEAR view_access_key_list carried no result")
        result["error"]?.jsonObject?.let { err ->
            val name = err["name"]?.jsonPrimitive?.content ?: "?"
            throw IllegalStateException("NEAR view_access_key_list rejected ($name)")
        }
        val keys = result["keys"]?.jsonArray
            ?: throw IllegalStateException("NEAR view_access_key_list carried no keys")
        return keys.map { element ->
            val entry = element.jsonObject
            val publicKey = entry["public_key"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("NEAR access key entry carried no public_key")
            val accessKey = entry["access_key"]?.jsonObject
                ?: throw IllegalStateException("NEAR access key entry carried no access_key")
            val nonce = accessKey["nonce"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: throw IllegalStateException("NEAR access key entry carried no nonce")
            // FullAccess keys carry permission as the
            // string "FullAccess"; FunctionCall keys carry
            // it as an object. Both shapes are live.
            val permElement = accessKey["permission"]
            val permission = when (permElement) {
                is JsonObject -> permElement["permission_kind"]?.jsonPrimitive?.content
                    ?: permElement.toString()
                is JsonPrimitive -> permElement.content
                else -> "?"
            }
            NearListedKey(publicKey = publicKey, nonce = nonce, permission = permission)
        }
    }

    /** The gas price (a decimal yocto string). */
    fun parseGasPrice(root: JsonObject): BigInteger {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("NEAR gas_price carried no result")
        return result["gas_price"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("NEAR gas_price carried no gas_price")
    }

    /** The latest block height from a status read. */
    fun parseLatestBlockHeight(root: JsonObject): Long {
        throwOnRpcError(root)
        val sync = root["result"]?.jsonObject?.get("sync_info")?.jsonObject
            ?: throw IllegalStateException("NEAR status carried no sync_info")
        return sync["latest_block_height"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("NEAR status carried no latest_block_height")
    }

    /**
     * The transaction hash from a broadcast_tx_commit
     * response. A Failure status throws a clean verdict
     * (SA-05: no raw provider text in the message).
     */
    fun parseBroadcast(root: JsonObject): String {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("NEAR broadcast carried no result")
        val status = result["status"]?.jsonObject
            ?: throw IllegalStateException("NEAR broadcast carried no status")
        val failure = status["Failure"]
        if (failure != null) {
            throw IllegalStateException("NEAR broadcast rejected") // SA-05: no raw body
        }
        val hash = result["transaction"]?.jsonObject?.get("hash")?.jsonPrimitive?.content
            ?: throw IllegalStateException("NEAR broadcast carried no transaction hash")
        return hash
    }

    /** The outcome from a tx read (SuccessValue vs Failure + the block hash). */
    fun parseTxStatus(root: JsonObject): NearTxStatus {
        throwOnRpcError(root)
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("NEAR tx carried no result")
        val status = result["status"]?.jsonObject
            ?: throw IllegalStateException("NEAR tx carried no status")
        val success = status["SuccessValue"] != null
        val blockHash = result["transaction_outcome"]?.jsonObject
            ?.get("block_hash")?.jsonPrimitive?.content
        return NearTxStatus(success = success, blockHash = blockHash)
    }

    /** The block height from a block read. */
    fun parseBlockHeight(root: JsonObject): Long {
        throwOnRpcError(root)
        val header = root["result"]?.jsonObject?.get("header")?.jsonObject
            ?: throw IllegalStateException("NEAR block carried no header")
        return header["height"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("NEAR block carried no height")
    }

    /** The block hash (base58) from a block read. */
    fun parseBlockHash(root: JsonObject): String {
        throwOnRpcError(root)
        val header = root["result"]?.jsonObject?.get("header")?.jsonObject
            ?: throw IllegalStateException("NEAR block carried no header")
        return header["hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("NEAR block carried no hash")
    }
}

/**
 * The keyless public NEAR endpoints, one auditable place.
 * rpc.mainnet.near.org was probed live from the VM on
 * 9 Dec 2026 (view_account for the test account, gas
 * price, a broadcast_tx_async of a garbage transaction
 * answering with a parse error — the method validating,
 * not dead) and archival-rpc.mainnet.near.org answered
 * a block read. The nearblocks API is RETIRED (its v1
 * endpoint answers 410 as of 22 Nov 2026) and is not
 * used. A failed read is an unknown balance under the
 * AUD-016 discipline, never a fabricated zero. No Upstream
 * endpoint is used anywhere, and no API key exists or
 * is ever embedded.
 */
object NearEndpoints {
    const val RPC = "https://rpc.mainnet.near.org"
    const val ARCHIVAL = "https://archival-rpc.mainnet.near.org"

    /** Every NEAR base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val HOSTS = listOf(RPC, ARCHIVAL)
    val ALL = HOSTS
}
