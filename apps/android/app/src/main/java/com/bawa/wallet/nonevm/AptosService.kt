package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R5 (UPSTREAM-DATA Batch 4c): the Aptos client — account,
 * CoinStore balance, gas-price estimate, broadcast and
 * confirmations, all over the Aptos Labs public fullnode
 * REST API (see [AptosEndpoints]). No Upstream endpoint is
 * used anywhere, and no API key exists or is ever
 * embedded.
 *
 * Failover: reads try the primary fullnode first, then
 * the api.mainnet host, and take the first HTTP-200
 * response that parses; a broadcast retries on a
 * TRANSPORT failure only — a parsed node rejection
 * (vm_error / sequence / invalid signature) is the node's
 * definitive answer and is never retried (the Cosmos
 * precedent: a parsed rejection is proof, not a dead
 * host). Every failure mode ends in a throw, which the
 * caller's runCatching turns into an unknown balance /
 * failed send under the AUD-016 discipline — never a
 * fabricated zero or a silent success.
 *
 * The 404 discipline (probed live 9 Dec 2026): the
 * fullnode answers a missing resource with HTTP 404 +
 * {"error_code":"resource_not_found", …} and a missing
 * account with account_not_found. Those 404s are the
 * node's attestation of absence — a CoinStore 404 means
 * the account holds 0 APT, an account 404 means sequence
 * 0 — so exactly an HTTP 404 maps to the absent value
 * and every other failure throws. [NonEvmHttp.getText]
 * discards the body on a non-2xx, so the mapping keys on
 * the status code alone; the URL is specific enough that
 * a host-level 404 cannot masquerade as a resource one.
 */
class AptosService {

    /** The account (sequence + whether it exists on-chain). */
    suspend fun account(address: String): AptosAccount {
        var lastError: Throwable? = null
        for (base in AptosEndpoints.HOSTS) {
            runCatching {
                val root = NonEvmHttp.parse(
                    NonEvmHttp.getText("$base/accounts/$address"),
                ).jsonObject
                return AptosParses.parseAccount(root)
            }.onFailure { e ->
                if (isHttp404(e)) return AptosAccount(sequence = 0L, exists = false)
                lastError = e
            }
        }
        throw IllegalStateException("Aptos account unreachable at ${AptosEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The native balance in octas (see [AptosParses.parseCoinStore]). */
    suspend fun balanceOctas(address: String): BigInteger {
        var lastError: Throwable? = null
        for (base in AptosEndpoints.HOSTS) {
            runCatching {
                val root = NonEvmHttp.parse(
                    NonEvmHttp.getText("$base/accounts/$address/resource/${AptosChains.APT_COIN_STORE}"),
                ).jsonObject
                return AptosParses.parseCoinStore(root)
            }.onFailure { e ->
                // The CoinStore 404: the account has never
                // held APT, so it holds 0 — the attestation
                // case, not a failed read (see the header).
                if (isHttp404(e)) return BigInteger.ZERO
                lastError = e
            }
        }
        throw IllegalStateException("Aptos balance unreachable at ${AptosEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The live gas-unit price estimate in octas (the gas_estimate figure). */
    suspend fun gasPrice(): Long {
        var lastError: Throwable? = null
        for (base in AptosEndpoints.HOSTS) {
            runCatching {
                val root = NonEvmHttp.parse(
                    NonEvmHttp.getText("$base/estimate_gas_price"),
                ).jsonObject
                return AptosParses.parseGasPrice(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("Aptos gas price unreachable at ${AptosEndpoints.HOSTS.size} host(s)", lastError)
    }

    /** The latest ledger version. */
    suspend fun ledgerVersion(): Long {
        var lastError: Throwable? = null
        for (base in AptosEndpoints.HOSTS) {
            runCatching {
                val root = NonEvmHttp.parse(
                    NonEvmHttp.getText(base),
                ).jsonObject
                return AptosParses.parseLedger(root)
            }.onFailure { lastError = it }
        }
        throw IllegalStateException("Aptos ledger unreachable at ${AptosEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Broadcasts a signed transaction (the WalletCore
     * submission JSON); returns the NODE-REPORTED
     * transaction hash (0x + 64 hex) — the only Aptos
     * hash that exists for tracking. No locally computed
     * hash is accepted, compared or logged: the formula
     * this wallet once used was disproven live
     * (OP-APTOS-HASH, 11 Dec 2026; see AptosAddress), and
     * an HTTP-200 acceptance already proves the node
     * reconstructed exactly the transaction we signed
     * (its signature verified against that
     * reconstruction — a different one is rejected
     * INVALID_SIGNATURE). Throws with the node's own
     * wording when the node rejects the transaction.
     */
    suspend fun broadcast(submissionJson: String): String {
        var lastError: Throwable? = null
        for (base in AptosEndpoints.HOSTS) {
            runCatching {
                val root = NonEvmHttp.parse(
                    // postJsonExact, not postJson: the
                    // fullnode rejects the "; charset=utf-8"
                    // OkHttp appends to a String body (see
                    // NonEvmHttp.postJsonExact).
                    NonEvmHttp.postJsonExact("$base/transactions", submissionJson),
                ).jsonObject
                val hash = AptosParses.parseBroadcast(root)
                return hash.lowercase()
            }.onFailure { e ->
                // A parsed node rejection is definitive —
                // never failed over to the second host (it
                // would answer the same way, and a second
                // broadcast attempt of the same signed
                // transaction is a duplicate submission, not
                // a retry). The rejection hides inside
                // NonEvmHttp's throw ("HTTP 400: {body}"),
                // like the TON HTTP-500 shape in Batch 4b.
                rejection(e)?.let { throw it }
                lastError = e
            }
        }
        throw IllegalStateException("Aptos broadcast unreachable at ${AptosEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Compatibility overload for callers not yet migrated
     * (WalletViewModel, owned by another worker this
     * batch). The second argument — historically a
     * locally computed "expected hash" — is IGNORED: it
     * is not compared, logged or tracked by. Remove once
     * the VM calls the single-argument form.
     */
    @Deprecated("Locally computed Aptos hashes are never tracked — use broadcast(submissionJson)")
    suspend fun broadcast(submissionJson: String, @Suppress("UNUSED_PARAMETER") ignoredLocalId: String): String =
        broadcast(submissionJson)

    /** One transaction by hash, or null when the fullnode has no record of it yet. */
    suspend fun txByHash(hash: String): AptosTx? {
        var lastError: Throwable? = null
        for (base in AptosEndpoints.HOSTS) {
            runCatching {
                val root = NonEvmHttp.parse(
                    NonEvmHttp.getText("$base/transactions/by_hash/$hash"),
                ).jsonObject
                return AptosParses.parseTxByHash(root)
            }.onFailure { e ->
                if (isHttp404(e)) return null
                lastError = e
            }
        }
        throw IllegalStateException("Aptos tx lookup unreachable at ${AptosEndpoints.HOSTS.size} host(s)", lastError)
    }

    /**
     * Confirmations for a broadcast transaction: latest
     * ledger version minus the transaction's version plus
     * one. Null whenever the count cannot be derived (an
     * unreadable tx, an unreadable ledger) — the caller
     * renders no line, never a guessed figure (the PR-6
     * rule the Cosmos confirmations already follow).
     */
    suspend fun confirmations(hash: String): Long? {
        val tx = txByHash(hash) ?: return null
        val tip = runCatching { ledgerVersion() }.getOrNull() ?: return null
        return (tip - tx.version + 1).coerceAtLeast(0L)
    }

    /** True when [e] is NonEvmHttp's HTTP-404 throw (see the header's 404 discipline). */
    private fun isHttp404(e: Throwable): Boolean =
        (e.message ?: "").startsWith("HTTP 404")

    /**
     * The node rejection hidden inside an HTTP-4xx throw
     * from [NonEvmHttp.postText] ("HTTP 400: {\"message\":
     * \"…\", \"error_code\": \"vm_error\"}"), or null when
     * the throw is not that shape. Only 4xx counts: a 429
     * or a proxy 502 stays a transport failure and fails
     * over.
     */
    private fun rejection(e: Throwable): IllegalStateException? {
        val message = e.message ?: return null
        if (!message.startsWith("HTTP 4")) return null
        val body = message.substringAfter(": ", "")
        return AptosParses.parseBroadcastRejection(body)
            ?.let { IllegalStateException(it) }
    }
}

/** The on-chain account a send signs with. */
data class AptosAccount(val sequence: Long, val exists: Boolean)

/** One transaction's inclusion state on Aptos. */
data class AptosTx(val version: Long, val hash: String, val success: Boolean)

/**
 * The pure parses behind [AptosService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4c-sui-aptos.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown, never
 * zero) except the not-found cases, where the fullnode's
 * 404 IS the attestation (handled in the service, not
 * here).
 */
object AptosParses {

    /** The sequence number from an account read (a decimal string). */
    fun parseAccount(root: JsonObject): AptosAccount {
        val sequence = root["sequence_number"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Aptos account carried no sequence_number")
        return AptosAccount(sequence = sequence, exists = true)
    }

    /** The APT balance from a CoinStore resource (data.coin.value is a decimal string). */
    fun parseCoinStore(root: JsonObject): BigInteger {
        val value = root["data"]?.jsonObject
            ?.get("coin")?.jsonObject
            ?.get("value")?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("Aptos CoinStore carried no coin value")
        return value
    }

    /** The gas-unit price estimate (gas_estimate is a number). */
    fun parseGasPrice(root: JsonObject): Long {
        return root["gas_estimate"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Aptos gas estimate carried no gas_estimate")
    }

    /** The latest ledger version from a ledger-info read (a decimal string). */
    fun parseLedger(root: JsonObject): Long {
        return root["ledger_version"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Aptos ledger info carried no ledger_version")
    }

    /**
     * The transaction hash from a broadcast response. The
     * hash must be the 0x + 64-hex form — anything else is
     * a hard failure, never a silent substitution.
     */
    fun parseBroadcast(root: JsonObject): String {
        val hash = root["hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Aptos broadcast response carried no hash")
        check(hash.length == 66 && hash.startsWith("0x")) {
            "Aptos broadcast reported a malformed hash: $hash"
        }
        return hash
    }

    /**
     * The node rejection inside an HTTP-4xx error body
     * ({"message":"…","error_code":"vm_error",
     * "vm_error_code":…}), or null when the body is not
     * that shape. The message is the node's own wording.
     */
    fun parseBroadcastRejection(body: String): String? {
        val root = runCatching { NonEvmHttp.parse(body).jsonObject }.getOrNull()
            ?: return null
        val message = root["message"]?.jsonPrimitive?.content ?: return null
        val code = root["error_code"]?.jsonPrimitive?.content ?: "?"
        return "Aptos broadcast rejected ($code): $message"
    }

    /** The inclusion state from a by_hash response. */
    fun parseTxByHash(root: JsonObject): AptosTx {
        val version = root["version"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Aptos tx carried no version")
        val hash = root["hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Aptos tx carried no hash")
        val success = root["success"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
            ?: throw IllegalStateException("Aptos tx carried no success flag")
        return AptosTx(version = version, hash = hash, success = success)
    }
}
