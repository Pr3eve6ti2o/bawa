package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * R6 (UPSTREAM-DATA Batch 4d): the Algorand client —
 * account, transaction params, broadcast and
 * confirmations, all over the public Algonode algod
 * API (see [AlgorandEndpoints]). No Upstream endpoint is
 * used anywhere, and no API key exists or is ever
 * embedded.
 *
 * There is NO verified fallback host: the Nodely
 * mainnet API answers "invalid token" (a gated host,
 * probed 9 Dec 2026) and the other candidates are
 * dead or keyed. A failed read is an unknown balance
 * under the AUD-016 discipline, never a fabricated
 * zero. A broadcast retries on a TRANSPORT failure
 * only — a parsed algod rejection (an HTTP 400 with
 * a message) is the node's definitive answer and is
 * never retried (the Cosmos precedent: a parsed
 * rejection is proof, not a dead host). Every failure
 * mode ends in a throw, which the caller's runCatching
 * turns into an unknown balance / failed send under
 * the AUD-016 discipline.
 *
 * The absent-account discipline (probed live 9 Dec
 * 2026): algod answers an unfunded account with
 * HTTP 404 + {"message":"account … not found"} — the
 * node's attestation that the account holds 0 ALGO.
 * Exactly that 404 maps to the absent value; every
 * other failure throws. (An account that has never
 * held ALGO and an account that held it and was
 * closed both answer this way; either way the
 * spendable balance is 0.)
 */
class AlgorandService {

    /** The account (balance + min-balance in microAlgos + whether it exists). */
    suspend fun account(address: String): AlgorandAccount {
        try {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${AlgorandEndpoints.ALGOD}/v2/accounts/$address"),
            ).jsonObject
            return AlgorandParses.parseAccount(root)
        } catch (e: Throwable) {
            if (isHttp404(e)) return AlgorandAccount(amountMicroAlgos = 0L, minBalanceMicroAlgos = 0L, exists = false)
            throw e
        }
    }

    /** The live transaction parameters (min fee, last round, genesis). */
    suspend fun txParams(): AlgorandTxParams {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${AlgorandEndpoints.ALGOD}/v2/transactions/params"),
        ).jsonObject
        return AlgorandParses.parseTxParams(root)
    }

    /** The last round (the chain tip). */
    suspend fun lastRound(): Long {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${AlgorandEndpoints.ALGOD}/v2/status"),
        ).jsonObject
        return AlgorandParses.parseStatus(root)
    }

    /**
     * Broadcasts a signed transaction (base64 msgpack);
     * returns the transaction id (52-char base32).
     * Throws with algod's own wording when the node
     * rejects the transaction — that rejection is the
     * caller's proof the endpoint is live, and the
     * wording is the node's own.
     */
    suspend fun broadcast(signedTxBase64: String): String {
        val bytes = android.util.Base64.decode(signedTxBase64, android.util.Base64.DEFAULT)
        val text = NonEvmHttp.postBytes(
            "${AlgorandEndpoints.ALGOD}/v2/transactions",
            bytes,
            "application/x-msgpack",
        )
        val root = NonEvmHttp.parse(text).jsonObject
        return AlgorandParses.parseBroadcast(root)
    }

    /** One transaction by id, or null when algod has no record of it yet. */
    suspend fun txById(txId: String): AlgorandTx? {
        try {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${AlgorandEndpoints.ALGOD}/v2/transactions/$txId"),
            ).jsonObject
            return AlgorandParses.parseTx(root)
        } catch (e: Throwable) {
            if (isHttp404(e)) return null
            throw e
        }
    }

    /**
     * Confirmations for a broadcast transaction: the
     * last round minus the transaction's confirmed
     * round plus one. Null whenever the count cannot
     * be derived — the caller renders no line, never a
     * guessed figure (the PR-6 rule).
     */
    suspend fun confirmations(txId: String): Long? {
        val tx = txById(txId) ?: return null
        val confirmedRound = tx.confirmedRound ?: return null
        val tip = runCatching { lastRound() }.getOrNull() ?: return null
        return (tip - confirmedRound + 1).coerceAtLeast(0L)
    }

    /** True when [e] is NonEvmHttp's HTTP-404 throw (see the header's 404 discipline). */
    private fun isHttp404(e: Throwable): Boolean =
        (e.message ?: "").startsWith("HTTP 404")
}

/** The on-chain Algorand account. */
data class AlgorandAccount(val amountMicroAlgos: Long, val minBalanceMicroAlgos: Long, val exists: Boolean)

/** The live Algorand transaction parameters. */
data class AlgorandTxParams(
    val minFeeMicroAlgos: Long,
    val lastRound: Long,
    val genesisHashBase64: String,
    val genesisId: String,
)

/** One transaction's inclusion state on Algorand. */
data class AlgorandTx(val txId: String, val confirmedRound: Long?)

/**
 * The pure parses behind [AlgorandService] —
 * JVM-testable against the live-probe response shapes
 * (see branches/IMPORTEDB4d-singles.md). Every parse throws
 * on a missing figure (the AUD-057 discipline:
 * unknown, never zero) except the not-found cases,
 * where algod's 404 IS the attestation (handled in
 * the service, not here).
 */
object AlgorandParses {

    /** The account from a /v2/accounts read. */
    fun parseAccount(root: JsonObject): AlgorandAccount {
        val amount = root["amount"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Algorand account carried no amount")
        val minBalance = root["min-balance"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Algorand account carried no min-balance")
        return AlgorandAccount(amountMicroAlgos = amount, minBalanceMicroAlgos = minBalance, exists = true)
    }

    /** The transaction parameters from a /v2/transactions/params read. */
    fun parseTxParams(root: JsonObject): AlgorandTxParams {
        val minFee = root["min-fee"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Algorand tx params carried no min-fee")
        val lastRound = root["last-round"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Algorand tx params carried no last-round")
        val genesisHash = root["genesis-hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Algorand tx params carried no genesis-hash")
        val genesisId = root["genesis-id"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Algorand tx params carried no genesis-id")
        return AlgorandTxParams(
            minFeeMicroAlgos = minFee,
            lastRound = lastRound,
            genesisHashBase64 = genesisHash,
            genesisId = genesisId,
        )
    }

    /** The last round from a /v2/status read. */
    fun parseStatus(root: JsonObject): Long {
        return root["last-round"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Algorand status carried no last-round")
    }

    /**
     * The transaction id from a broadcast response.
     * A rejection arrives as an HTTP-400 throw from
     * NonEvmHttp ("HTTP 400: {\"message\":\"…\"}"), so
     * this parse only ever sees the success shape —
     * but a missing txId is still a hard failure.
     */
    fun parseBroadcast(root: JsonObject): String {
        val txId = root["txId"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Algorand broadcast response carried no txId")
        check(txId.length == 52) { "Algorand broadcast reported a malformed txId: $txId" }
        return txId
    }

    /** The inclusion state from a /v2/transactions read. */
    fun parseTx(root: JsonObject): AlgorandTx {
        val tx = root["transaction"]?.jsonObject
            ?: throw IllegalStateException("Algorand tx carried no transaction")
        val txId = tx["id"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Algorand tx carried no id")
        val confirmedRound = tx["confirmed-round"]?.jsonPrimitive?.content?.toLongOrNull()
        return AlgorandTx(txId = txId, confirmedRound = confirmedRound)
    }
}

/**
 * The keyless public Algorand endpoint, one auditable
 * place. mainnet-api.algonode.cloud (the Algonode
 * public algod) was probed live from the VM on 9 Dec
 * 2026 (account read, transaction params, status, a
 * broadcast of garbage bytes answering 400 with a
 * parse error — the method validating, not dead).
 * There is NO verified fallback host: Nodely's
 * mainnet API answers "invalid token", and the other
 * candidates are dead or keyed. A failed read is an
 * unknown balance under the AUD-016 discipline, never
 * a fabricated zero. No Upstream endpoint is used anywhere,
 * and no API key exists or is ever embedded.
 */
object AlgorandEndpoints {
    const val ALGOD = "https://mainnet-api.algonode.cloud"

    /** Every Algorand base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(ALGOD)
}
