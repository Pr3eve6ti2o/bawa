package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * R6 (UPSTREAM-DATA Batch 4d): the Stellar client —
 * account, fee stats, broadcast and confirmations,
 * all over the Stellar Foundation's public Horizon
 * API (see [StellarEndpoints]). No Upstream endpoint is
 * used anywhere, and no API key exists or is ever
 * embedded.
 *
 * There is NO verified fallback host: the candidates
 * probed on 9 Dec 2026 (horizon-testnet for the wrong
 * network, third-party explorers) are not mainnet
 * Horizon equivalents. A failed read is an unknown
 * balance under the AUD-016 discipline, never a
 * fabricated zero. A broadcast retries on a TRANSPORT
 * failure only — a parsed Horizon rejection (an HTTP
 * 400 with result_codes) is the network's definitive
 * answer and is never retried (the Cosmos precedent:
 * a parsed rejection is proof, not a dead host).
 * Every failure mode ends in a throw, which the
 * caller's runCatching turns into an unknown balance /
 * failed send under the AUD-016 discipline.
 *
 * The absent-account discipline (probed live 9 Dec
 * 2026): Horizon answers an unfunded account with
 * HTTP 404 + "Resource Missing" — the network's
 * attestation that the account holds 0 XLM. Exactly
 * that 404 maps to the absent value; every other
 * failure throws.
 */
class StellarService {

    companion object {
        /**
         * The Stellar public network passphrase
         * ("Public Global Stellar Network ; September
         * 2015") — a public protocol constant, not a
         * secret, and what every Stellar wallet signs
         * with. It is the T1 networkId for Stellar.
         */
        const val NETWORK_PASSPHRASE: String = "Public Global Stellar Network ; September 2015"
    }

    /** The account (sequence + native balance in stroops + whether it exists). */
    suspend fun account(address: String): StellarAccount {
        try {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${StellarEndpoints.HORIZON}/accounts/$address"),
            ).jsonObject
            return StellarParses.parseAccount(root)
        } catch (e: Throwable) {
            if (isHttp404(e)) return StellarAccount(sequence = 0L, balanceStroops = 0L, exists = false)
            throw e
        }
    }

    /** The last ledger's base fee in stroops (the fee a transaction should carry). */
    suspend fun baseFeeStroops(): Long {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${StellarEndpoints.HORIZON}/fee_stats"),
        ).jsonObject
        return StellarParses.parseBaseFee(root)
    }

    /** The last ledger number Horizon has ingested. */
    suspend fun lastLedger(): Long {
        val root = NonEvmHttp.parse(
            NonEvmHttp.getText("${StellarEndpoints.HORIZON}/fee_stats"),
        ).jsonObject
        return StellarParses.parseLastLedger(root)
    }

    /**
     * Broadcasts a signed transaction envelope (base64
     * XDR); returns the transaction hash (64 hex).
     * Throws with Horizon's own wording when the network
     * rejects the transaction — that rejection is the
     * caller's proof the endpoint is live, and the
     * wording is Horizon's own.
     */
    suspend fun broadcast(envelopeBase64: String): String {
        val body = "tx=" + java.net.URLEncoder.encode(envelopeBase64, Charsets.UTF_8.name())
        val text = NonEvmHttp.postText(
            "${StellarEndpoints.HORIZON}/transactions",
            body,
            "application/x-www-form-urlencoded",
        )
        val root = NonEvmHttp.parse(text).jsonObject
        return StellarParses.parseBroadcast(root)
    }

    /** One transaction by hash, or null when Horizon has no record of it yet. */
    suspend fun txByHash(hash: String): StellarTx? {
        try {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${StellarEndpoints.HORIZON}/transactions/$hash"),
            ).jsonObject
            return StellarParses.parseTx(root)
        } catch (e: Throwable) {
            if (isHttp404(e)) return null
            throw e
        }
    }

    /**
     * Confirmations for a broadcast transaction: the
     * last ledger minus the transaction's ledger plus
     * one. Null whenever the count cannot be derived —
     * the caller renders no line, never a guessed figure
     * (the PR-6 rule).
     */
    suspend fun confirmations(hash: String): Long? {
        val tx = txByHash(hash) ?: return null
        if (!tx.successful) return null
        val tip = runCatching { lastLedger() }.getOrNull() ?: return null
        return (tip - tx.ledger + 1).coerceAtLeast(0L)
    }

    /** True when [e] is NonEvmHttp's HTTP-404 throw (see the header's 404 discipline). */
    private fun isHttp404(e: Throwable): Boolean =
        (e.message ?: "").startsWith("HTTP 404")
}

/** The on-network Stellar account. */
data class StellarAccount(val sequence: Long, val balanceStroops: Long, val exists: Boolean)

/** One transaction's inclusion state on Stellar. */
data class StellarTx(val hash: String, val ledger: Long, val successful: Boolean)

/**
 * The pure parses behind [StellarService] —
 * JVM-testable against the live-probe response shapes
 * (see branches/IMPORTEDB4d-singles.md). Every parse throws
 * on a missing figure (the AUD-057 discipline:
 * unknown, never zero) except the not-found cases,
 * where Horizon's 404 IS the attestation (handled in
 * the service, not here).
 */
object StellarParses {

    /** The account from an /accounts read (balances are decimal XLM strings, 7 places). */
    fun parseAccount(root: JsonObject): StellarAccount {
        val sequence = root["sequence"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Stellar account carried no sequence")
        val balances = root["balances"]?.jsonArray
            ?: throw IllegalStateException("Stellar account carried no balances")
        var native: String? = null
        for (entry in balances) {
            val obj = entry.jsonObject
            if (obj["asset_type"]?.jsonPrimitive?.content == "native") {
                native = obj["balance"]?.jsonPrimitive?.content
            }
        }
        val balanceText = native
            ?: throw IllegalStateException("Stellar account carried no native balance")
        // A decimal XLM string with 7 places → stroops,
        // exact (a fractional stroop is impossible).
        val stroops = runCatching {
            java.math.BigDecimal(balanceText).movePointRight(7).longValueExact()
        }.getOrElse {
            throw IllegalStateException("Stellar account carried an unparseable balance: $balanceText")
        }
        return StellarAccount(sequence = sequence, balanceStroops = stroops, exists = true)
    }

    /** The base fee from a /fee_stats read. */
    fun parseBaseFee(root: JsonObject): Long {
        return root["last_ledger_base_fee"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Stellar fee_stats carried no last_ledger_base_fee")
    }

    /** The last ledger from a /fee_stats read. */
    fun parseLastLedger(root: JsonObject): Long {
        return root["last_ledger"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Stellar fee_stats carried no last_ledger")
    }

    /**
     * The transaction hash from a submit response.
     * A rejection arrives as an HTTP-400 throw from
     * NonEvmHttp ("HTTP 400: {…extras.result_codes…}"),
     * so this parse only ever sees the success shape —
     * but a missing hash is still a hard failure.
     */
    fun parseBroadcast(root: JsonObject): String {
        val hash = root["hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Stellar broadcast response carried no hash")
        check(hash.length == 64) { "Stellar broadcast reported a malformed hash: $hash" }
        return hash
    }

    /** The inclusion state from a /transactions read. */
    fun parseTx(root: JsonObject): StellarTx {
        val hash = root["hash"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("Stellar tx carried no hash")
        val ledger = root["ledger"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("Stellar tx carried no ledger")
        val successful = root["successful"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
            ?: throw IllegalStateException("Stellar tx carried no successful flag")
        return StellarTx(hash = hash, ledger = ledger, successful = successful)
    }

    /**
     * The rejection inside a Horizon HTTP-400 error body
     * ({"title":"Transaction Failed", "extras":
     * {"result_codes":{"transaction":"tx_…",
     * "operations":["op_…"]}}}), or null when the body
     * is not that shape. The wording is Horizon's own.
     */
    fun parseBroadcastRejection(body: String): String? {
        val root = runCatching { NonEvmHttp.parse(body).jsonObject }.getOrNull()
            ?: return null
        val codes = root["extras"]?.jsonObject?.get("result_codes")?.jsonObject ?: return null
        val txCode = codes["transaction"]?.jsonPrimitive?.content ?: return null
        val opCodes = codes["operations"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.content }
            ?.joinToString(",") ?: ""
        val detail = root["detail"]?.jsonPrimitive?.content ?: root["title"]?.jsonPrimitive?.content ?: ""
        return "Stellar broadcast rejected ($txCode${if (opCodes.isNotEmpty()) "/$opCodes" else ""}): $detail"
    }
}

/**
 * The keyless public Stellar endpoint, one auditable
 * place. horizon.stellar.org (the Stellar Foundation's
 * public Horizon) was probed live from the VM on 9 Dec
 * 2026 (account 404 for the unfunded test account,
 * /fee_stats answering, a submit of a garbage envelope
 * answering 400 with result_codes — the method
 * validating, not dead). There is NO verified fallback
 * host. A failed read is an unknown balance under the
 * AUD-016 discipline, never a fabricated zero. No Upstream
 * endpoint is used anywhere, and no API key exists or
 * is ever embedded.
 *
 * NETWORK_PASSPHRASE is the Stellar public network
 * passphrase ("Public Global Stellar Network ;
 * September 2015") — it is a public protocol constant,
 * not a secret, and it is what every Stellar wallet
 * signs with. It is the T1 networkId for Stellar.
 */
object StellarEndpoints {
    const val HORIZON = "https://horizon.stellar.org"

    /** Every Stellar base URL the service uses — pinned by test
     *  to contain no Upstream service string. */
    val ALL = listOf(HORIZON)
}
