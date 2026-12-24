package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger

/**
 * R2 (UPSTREAM-DATA Batch 4b): the TON client — balance,
 * sequence number, fee estimation and broadcast. All
 * keyless public endpoints (see [TonEndpoints]); no Upstream
 * endpoint is used anywhere, and no API key exists or is
 * ever embedded.
 *
 * Failover: reads try toncenter first, then tonapi, and
 * take the first HTTP-200 response that parses; a
 * broadcast retries on a TRANSPORT failure only — a parsed
 * node rejection ({"ok":false, …}) is the node's definitive
 * answer and is never retried (the Cosmos precedent: a
 * parsed rejection is proof, not a dead host). Every
 * failure mode ends in a throw, which the caller's
 * runCatching turns into an unknown balance / failed send
 * under the AUD-016 discipline — never a fabricated zero
 * or a silent success.
 */
class TonService {

    /** The native balance in nano-TON (see [TonParses.parseBalance]). */
    suspend fun balanceNano(address: String): BigInteger {
        // toncenter's getAddressBalance answers a bare
        // result string; tonapi's /v2/accounts answers a
        // numeric balance. The two disagree on shape, so
        // each host gets its own parse.
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${TonEndpoints.TONCENTER}/getAddressBalance?address=$address"),
            ).jsonObject
            return TonParses.parseToncenterBalance(root)
        }.onFailure { lastError = it }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${TonEndpoints.TONAPI}/accounts/$address"),
            ).jsonObject
            return TonParses.parseTonapiBalance(root)
        }.onFailure { lastError = it }
        throw IllegalStateException("TON balance unreachable at 2 host(s)", lastError)
    }

    /** The wallet's current sequence number (the next message signs with it). */
    suspend fun seqno(address: String): Long {
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.getText("${TonEndpoints.TONAPI}/wallet/$address/seqno"),
            ).jsonObject
            return TonParses.parseTonapiSeqno(root)
        }.onFailure { lastError = it }
        runCatching {
            val body = """{"address":"$address","method":"seqno","stack":[]}"""
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TonEndpoints.TONCENTER}/runGetMethod", body),
            ).jsonObject
            return TonParses.parseToncenterSeqno(root)
        }.onFailure { lastError = it }
        throw IllegalStateException("TON seqno unreachable at 2 host(s)", lastError)
    }

    /**
     * The fee in nano-TON for the signed external message
     * [bocBase64], simulated by toncenter against the
     * account's current state. Returns null when the
     * estimate read fails — the caller falls back to the
     * documented pin ([TonChains.TON_FEE_FALLBACK_NANO]),
     * never to zero.
     */
    suspend fun estimateFee(address: String, bocBase64: String): Long? = runCatching {
        val body = """{"address":"$address","body":"$bocBase64","ignore_chksig":false}"""
        val root = NonEvmHttp.parse(
            NonEvmHttp.postJson("${TonEndpoints.TONCENTER}/estimateFee", body),
        ).jsonObject
        TonParses.parseEstimateFee(root)
    }.getOrNull()

    /**
     * Broadcasts a signed external-message BOC (base64);
     * returns the transaction hash (lowercase hex — the
     * signer's own message hash, which sendBocReturnHash
     * reports in the same form). Throws with the node's
     * error when the node rejects the message — that
     * rejection is the caller's proof the endpoint is live,
     * and the wording is the node's own.
     */
    suspend fun broadcast(bocBase64: String, messageHashHex: String): String {
        val body = """{"boc":"$bocBase64"}"""
        var lastError: Throwable? = null
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TonEndpoints.TONCENTER}/sendBocReturnHash", body),
            ).jsonObject
            return TonParses.parseSendBocReturnHash(root, messageHashHex)
        }.onFailure { e ->
            // A parsed node rejection is definitive — never
            // failed over to the second host (it would
            // answer the same way, and a second broadcast
            // attempt of the same signed message is a
            // duplicate submission, not a retry).
            if (e is IllegalStateException && e.message?.startsWith("TON broadcast rejected") == true) throw e
            // toncenter answers a rejected message with HTTP
            // 500 + a JSON body {"ok":false,"error":"…"} —
            // the same class as the Celestia HTTP-500 gRPC
            // finding in Batch 4a: a definitive node
            // rejection hiding inside NonEvmHttp's throw,
            // not a dead host. Verified live 9 Dec 2026
            // (garbage BOC → HTTP 500 INVALID_BAG_OF_CELLS).
            http500Rejection(e)?.let { throw it }
            lastError = e
        }
        runCatching {
            val root = NonEvmHttp.parse(
                NonEvmHttp.postJson("${TonEndpoints.TONCENTER}/sendBoc", body),
            ).jsonObject
            TonParses.parseSendBoc(root)
            return messageHashHex
        }.onFailure { e ->
            if (e is IllegalStateException && e.message?.startsWith("TON broadcast rejected") == true) throw e
            http500Rejection(e)?.let { throw it }
            lastError = e
        }
        throw IllegalStateException("TON broadcast unreachable at toncenter (sendBocReturnHash + sendBoc)", lastError)
    }

    /**
     * The node rejection hidden inside an HTTP-500 throw from
     * [NonEvmHttp.postText] ("HTTP 500: {\"ok\":false,
     * \"error\":\"…\"}"), or null when the throw is not that
     * shape. Only HTTP 500 counts: other statuses (a 429, a
     * proxy 502) stay transport failures and fail over.
     */
    private fun http500Rejection(e: Throwable): IllegalStateException? {
        val message = e.message ?: return null
        if (!message.startsWith("HTTP 500: ")) return null
        return TonParses.parseHttp500Rejection(message.removePrefix("HTTP 500: ").trim())
            ?.let { IllegalStateException(it) }
    }
}

/**
 * The pure parses behind [TonService] — JVM-testable
 * against the live-probe response shapes (see
 * branches/IMPORTEDB4b-ton-tron.md). Every parse throws on a
 * missing figure (the AUD-057 discipline: unknown, never
 * zero) except [parseTonapiBalance]'s nonexist case, where
 * a present "status":"nonexist" with a numeric balance IS
 * the attestation of the balance (0 for a never-deployed
 * wallet).
 */
object TonParses {

    /** toncenter getAddressBalance: {"ok":true,"result":"<nano as string>"}. */
    fun parseToncenterBalance(root: JsonObject): BigInteger {
        if (root["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(
                "toncenter getAddressBalance rejected: ${root["error"]?.jsonPrimitive?.content ?: "no ok"}",
            )
        }
        return root["result"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("toncenter getAddressBalance carried no result")
    }

    /** tonapi /v2/accounts: {"balance":<nano as number>,"status":"active"|"nonexist",…}. */
    fun parseTonapiBalance(root: JsonObject): BigInteger {
        return root["balance"]?.jsonPrimitive?.content?.toBigIntegerOrNull()
            ?: throw IllegalStateException("tonapi account carried no balance")
    }

    /** tonapi /v2/wallet/{addr}/seqno: {"seqno":<number>}. */
    fun parseTonapiSeqno(root: JsonObject): Long {
        return root["seqno"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("tonapi seqno carried no seqno")
    }

    /**
     * toncenter runGetMethod seqno:
     * {"ok":true,"result":{"exit_code":0,"stack":[["num","0x<hex>"]]}}.
     * The exit code MUST be 0: on an uninitialized account
     * the method does not exist and the node answers
     * exit_code -13 with a meaningless stack (0x14c97 was
     * seen live for the undeployed test wallet) — reading
     * that stack as a seqno would sign a message that can
     * never succeed. A non-zero exit code is a failed read,
     * never a seqno.
     */
    fun parseToncenterSeqno(root: JsonObject): Long {
        if (root["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(
                "toncenter runGetMethod rejected: ${root["error"]?.jsonPrimitive?.content ?: "no ok"}",
            )
        }
        val result = root["result"]?.jsonObject
            ?: throw IllegalStateException("toncenter runGetMethod carried no result")
        val exitCode = result["exit_code"]?.jsonPrimitive?.content?.toLongOrNull()
            ?: throw IllegalStateException("toncenter runGetMethod carried no exit_code")
        if (exitCode != 0L) {
            throw IllegalStateException(
                "toncenter runGetMethod seqno failed (exit_code $exitCode)",
            )
        }
        val stack = result["stack"]?.jsonArray
            ?: throw IllegalStateException("toncenter runGetMethod carried no stack")
        val first = stack.firstOrNull()?.jsonArray
            ?: throw IllegalStateException("toncenter runGetMethod stack is empty")
        val hex = first.getOrNull(1)?.jsonPrimitive?.content
            ?: throw IllegalStateException("toncenter runGetMethod stack entry carried no value")
        return hex.removePrefix("0x").toLongOrNull(16)
            ?: throw IllegalStateException("toncenter runGetMethod seqno is not hex: $hex")
    }

    /**
     * toncenter estimateFee:
     * {"ok":true,"result":{"source_fees":{"in_fwd_fee":…,"storage_fee":…,"gas_fee":…,"fwd_fee":…},…}}.
     * The total is the sum of the four source fees.
     */
    fun parseEstimateFee(root: JsonObject): Long {
        if (root["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(
                "toncenter estimateFee rejected: ${root["error"]?.jsonPrimitive?.content ?: "no ok"}",
            )
        }
        val fees = root["result"]?.jsonObject?.get("source_fees")?.jsonObject
            ?: throw IllegalStateException("toncenter estimateFee carried no source_fees")
        var total = 0L
        for (key in listOf("in_fwd_fee", "storage_fee", "gas_fee", "fwd_fee")) {
            val value = fees[key]?.jsonPrimitive?.content?.toLongOrNull()
                ?: throw IllegalStateException("toncenter estimateFee source_fees carried no $key")
            total += value
        }
        return total
    }

    /**
     * toncenter sendBocReturnHash: {"ok":true,"result":"<hash>"}
     * on success; {"ok":false,"error":"…","code":500} on a
     * node rejection. The returned hash must equal the
     * signer's message hash — a mismatch is a hard failure,
     * never a silent substitution.
     */
    fun parseSendBocReturnHash(root: JsonObject, messageHashHex: String): String {
        if (root["ok"]?.jsonPrimitive?.content != "true") {
            val error = root["error"]?.jsonPrimitive?.content ?: "node rejected the message"
            throw IllegalStateException("TON broadcast rejected: $error")
        }
        val hash = root["result"]?.jsonPrimitive?.content
            ?: throw IllegalStateException("toncenter sendBocReturnHash carried no result")
        check(hash.lowercase() == messageHashHex.lowercase()) {
            "toncenter reported hash $hash, signer computed $messageHashHex"
        }
        return hash.lowercase()
    }

    /** toncenter sendBoc: {"ok":true} on acceptance. */
    fun parseSendBoc(root: JsonObject) {
        if (root["ok"]?.jsonPrimitive?.content != "true") {
            val error = root["error"]?.jsonPrimitive?.content ?: "node rejected the message"
            throw IllegalStateException("TON broadcast rejected: $error")
        }
    }

    /**
     * The rejection inside an HTTP-500 throw body:
     * {"ok":false,"error":"…","code":500} (what toncenter
     * answers for a malformed or unfunded message) — the
     * "TON broadcast rejected: …" message, or null when the
     * body is not that shape. JVM-tested against the live
     * garbage-BOC fixture.
     */
    fun parseHttp500Rejection(body: String): String? {
        val root = runCatching {
            NonEvmHttp.parse(body).jsonObject
        }.getOrNull() ?: return null
        if (root["ok"]?.jsonPrimitive?.content == "true") return null
        val error = root["error"]?.jsonPrimitive?.content ?: return null
        return "TON broadcast rejected: $error"
    }
}
