package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R6 (UPSTREAM-DATA Batch 4d): the XRP client — account,
 * fee, broadcast and confirmations, all over the public
 * rippled JSON-RPC API (see [XrpEndpoints]). No Upstream
 * endpoint is used anywhere, and no API key exists or
 * is ever embedded.
 *
 * Failover: reads try the primary rippled host first,
 * then the cluster, and take the first HTTP-200 response
 * that parses; a broadcast retries on a TRANSPORT
 * failure only — a parsed node rejection (an
 * engine_result other than tesSUCCESS, or an
 * actNotFound-style error) is the node's definitive
 * answer and is never retried (the Cosmos precedent:
 * a parsed rejection is proof, not a dead host).
 * Every failure mode ends in a throw, which the
 * caller's runCatching turns into an unknown balance /
 * failed send under the AUD-016 discipline — never a
 * fabricated zero or a silent success.
 *
 * The absent-account discipline (probed live 9 Dec
 * 2026): rippled answers an unfunded account with
 * HTTP 200 + result.error "actNotFound" — the node's
 * attestation that the account holds 0 XRP and has no
 * sequence. Exactly that error maps to the absent
 * value; every other failure throws.
 */
class XrpService {

    /** The account (balance in drops + sequence + whether it exists on-ledger). */
    suspend fun accountInfo(address: String): XrpAccount {
        var lastError: Throwable? = null
        for (base in XrpEndpoints.HOSTS) {
            runCatching {
                val body = """{"method":"account_info","params":[{"account":"$address","ledger_index":"validated","strict":true}]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return XrpParses.parseAccountInfo(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("XRP account unreachable at ${XrpEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The live fee figures in drops (base fee + open-ledger fee). */
    suspend fun fee(): XrpFee {
        var lastError: Throwable? = null
        for (base in XrpEndpoints.HOSTS) {
            runCatching {
                val body = """{"method":"fee","params":[]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return XrpParses.parseFee(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("XRP fee unreachable at ${XrpEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Broadcasts a signed transaction (the WalletCore
     * binary blob as hex); returns the transaction hash
     * (64 uppercase hex). Throws with the node's own
     * wording when the node rejects the transaction —
     * that rejection is the caller's proof the endpoint
     * is live, and the wording is the node's own.
     */
    suspend fun broadcast(signedTxHex: String): String {
        var lastError: Throwable? = null
        for (base in XrpEndpoints.HOSTS) {
            runCatching {
                val body = """{"method":"submit","params":[{"tx_blob":"$signedTxHex"}]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return XrpParses.parseBroadcast(root)
            }.onFailure { e ->
                // A parsed node rejection is definitive —
                // never failed over to the second host (it
                // would answer the same way, and a second
                // submit of the same signed transaction is
                // a duplicate submission, not a retry).
                rejection(e)?.let { throw it }
                lastError = e
            }
        }
        throw IllegalStateException("XRP broadcast unreachable at ${XrpEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** One transaction by hash, or null when the ledger has no record of it yet. */
    suspend fun txByHash(hash: String): XrpTx? {
        var lastError: Throwable? = null
        for (base in XrpEndpoints.HOSTS) {
            runCatching {
                val body = """{"method":"tx","params":[{"transaction":"$hash","binary":false}]}"""
                val root = NonEvmHttp.parse(NonEvmHttp.postJsonExact(base, body)).jsonObject
                return XrpParses.parseTx(root)
            }.onFailure { e ->
                if (isNotFound(e)) return null
                lastError = e
            }
        }
        throw IllegalStateException("XRP tx lookup unreachable at ${XrpEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Confirmations for a broadcast transaction: the
     * current ledger index minus the transaction's
     * ledger index plus one. Null whenever the count
     * cannot be derived — the caller renders no line,
     * never a guessed figure (the PR-6 rule).
     */
    suspend fun confirmations(hash: String): Long? {
        val tx = txByHash(hash) ?: return null
        if (!tx.validated) return null
        val current = runCatching { accountInfo(tx.account).ledgerIndex }.getOrNull()
            ?: runCatching { fee().ledgerIndex }.getOrNull()
            ?: return null
        return (current - tx.ledgerIndex + 1).coerceAtLeast(0L)
    }

    /** True when [e] is a rippled "transaction not found" answer. */
    private fun isNotFound(e: Throwable): Boolean =
        (e.message ?: "").contains("txnNotFound")

    /**
     * The node rejection hidden inside a throw from a
     * broadcast attempt (an engine_result other than
     * tesSUCCESS, or a result.error), or null when the
     * throw is not that shape.
     */
    private fun rejection(e: Throwable): IllegalStateException? {
        val message = e.message ?: return null
        return if (message.startsWith("XRP broadcast rejected")) {
            IllegalStateException(message)
        } else {
            null
        }
    }
}

/** The on-ledger XRP account a send signs with. */
data class XrpAccount(
    val balanceDrops: BigInteger,
    val sequence: Int,
    val ledgerIndex: Long,
    val exists: Boolean,
)

/** The live XRP fee figures, in drops. */
data class XrpFee(
    val baseFeeDrops: Long,
    val openLedgerFeeDrops: Long,
    val ledgerIndex: Long,
)

/** One transaction's inclusion state on the XRP Ledger. */
data class XrpTx(
    val hash: String,
    val ledgerIndex: Long,
    val validated: Boolean,
    val account: String,
)

/**
 * The pure parses behind [XrpService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4d-singles.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown,
 * never zero) except the not-found cases, where the
 * node's answer IS the attestation.
 */
object XrpParses {

    /** The account from an account_info read. */
    fun parseAccountInfo(root: JsonObject): XrpAccount {
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("XRP account_info carried no result")
        val error = result["error"]?.jsonPrimitive?.content
        if (error != null) {
            if (error == "actNotFound") {
                return XrpAccount(
                    balanceDrops = BigInteger.ZERO,
                    sequence = 0,
                    ledgerIndex = result["ledger_current_index"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
                    exists = false,
                )
            }
            throw IllegalStateException("XRP account_info rejected ($error): ${result["error_message"]?.jsonPrimitive?.content}")
        }
        val data = result["account_data"]?.jsonObject
            ?: throw IllegalStateException("XRP account_info carried no account_data")
        val balance = data["Balance"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("XRP account_data carried no Balance")
        val sequence = data["Sequence"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: throw IllegalStateException("XRP account_data carried no Sequence")
        val ledgerIndex = result["ledger_current_index"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: result["ledger_index"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("XRP account_info carried no ledger index")
        return XrpAccount(balanceDrops = balance, sequence = sequence, ledgerIndex = ledgerIndex, exists = true)
    }

    /** The fee figures from a fee read. */
    fun parseFee(root: JsonObject): XrpFee {
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("XRP fee carried no result")
        val drops = result["drops"]?.jsonObject
            ?: throw IllegalStateException("XRP fee carried no drops")
        val base = drops["base_fee"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("XRP fee carried no base_fee")
        val open = drops["open_ledger_fee"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("XRP fee carried no open_ledger_fee")
        val ledgerIndex = result["ledger_current_index"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("XRP fee carried no ledger_current_index")
        return XrpFee(baseFeeDrops = base, openLedgerFeeDrops = open, ledgerIndex = ledgerIndex)
    }

    /**
     * The transaction hash from a submit response.
     * Throws with the node's own wording on any
     * rejection — the engine_result is the node's
     * verdict on the signed transaction.
     */
    fun parseBroadcast(root: JsonObject): String {
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("XRP submit carried no result")
        val error = result["error"]?.jsonPrimitive?.content
        if (error != null) {
            throw IllegalStateException(
                "XRP broadcast rejected ($error): ${result["error_message"]?.jsonPrimitive?.content}",
            )
        }
        val engineResult = result["engine_result"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("XRP submit carried no engine_result")
        if (engineResult != "tesSUCCESS") {
            throw IllegalStateException(
                "XRP broadcast rejected ($engineResult): ${result["engine_result_message"]?.jsonPrimitive?.content}",
            )
        }
        val hash = result["tx_json"]?.jsonObject?.get("hash")?.jsonPrimitive?.content
            ?: throw IllegalStateException("XRP submit carried no tx hash")
        return hash
    }

    /** The inclusion state from a tx read. */
    fun parseTx(root: JsonObject): XrpTx {
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("XRP tx carried no result")
        val error = result["error"]?.jsonPrimitive?.content
        if (error != null) {
            throw IllegalStateException("XRP tx lookup ($error): ${result["error_message"]?.jsonPrimitive?.content}")
        }
        val hash = result["hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("XRP tx carried no hash")
        val ledgerIndex = result["ledger_index"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("XRP tx carried no ledger_index")
        val validated = result["validated"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
            ?: throw IllegalStateException("XRP tx carried no validated flag")
        val account = result["Account"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("XRP tx carried no Account")
        return XrpTx(hash = hash, ledgerIndex = ledgerIndex, validated = validated, account = account)
    }
}

/**
 * The keyless public XRP endpoints, one auditable place.
 * s1.ripple.com:51234 (the public rippled host) was
 * probed live from the VM on 9 Dec 2026 (account_info
 * for the test account, fee, submit answering a
 * garbage blob with a parse error — the method
 * validating, not dead) and xrplcluster.com answered
 * the same account_info. There is no verified third
 * host. A failed read is an unknown balance under the
 * AUD-016 discipline, never a fabricated zero. No Upstream
 * endpoint is used anywhere, and no API key exists or
 * is ever embedded.
 */
object XrpEndpoints {
    const val RIPPLED = "https://s1.ripple.com:51234/"
    const val CLUSTER = "https://xrplcluster.com/"

    /** Every XRP base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val HOSTS = listOf(RIPPLED, CLUSTER)
    val ALL = HOSTS
}
