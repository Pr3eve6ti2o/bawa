package com.bawa.wallet.nonevm

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * OP-TON-CONF: TON confirmation polling. TON has no
 * height-based confirmation count to derive (the recorded
 * reason tonConfirmations returned null), but inclusion
 * IS observable two independent ways, and this reader
 * uses both:
 * 1. tonapi's /blockchain/messages/{msg_id}/transaction —
 *    the transaction a broadcast external message landed
 *    in, with its success/aborted verdict. A 404 / absent
 *    transaction means "not included yet", never failure.
 * 2. The wallet seqno advancing past the signed seqno —
 *    the contract only increments it by executing our
 *    message, so seqno > signedSeqno proves inclusion
 *    even when the indexer lags.
 * Once included in a masterchain-referenced block a TON
 * transaction is final (no reorg depth to count), so the
 * confirmation count reported to the existing UI contract
 * is 1 when confirmed, 0 while pending, and null when
 * neither read can answer — never a guessed figure.
 */
enum class TonTxState { PENDING, CONFIRMED, FAILED, UNKNOWN }

data class TonConfirmation(
    val state: TonTxState,
    /** The landed transaction hash, when the indexer knows it. */
    val transactionHash: String?,
    /** 1 = final, 0 = pending/failed, null = unknown. */
    val confirmations: Long?,
)

object TonConfirmationParses {

    /**
     * tonapi transaction-by-message-hash body:
     * {"hash":…,"success":true,"aborted":false,"lt":…}.
     * Returns null for an absent/empty body (not included
     * yet); throws on a present body with no verdict.
     */
    fun parseMessageTransaction(root: JsonObject): TonConfirmation? {
        val hash = root["hash"]?.jsonPrimitive?.content
        val success = root["success"]?.jsonPrimitive?.content
        if (hash.isNullOrBlank() && success == null) return null
        val aborted = root["aborted"]?.jsonPrimitive?.content == "true"
        return when {
            aborted || success == "false" ->
                TonConfirmation(TonTxState.FAILED, hash, 0L)
            success == "true" ->
                TonConfirmation(TonTxState.CONFIRMED, hash, 1L)
            else -> throw IllegalStateException(
                "tonapi transaction carried no success verdict",
            )
        }
    }

    /** Seqno-advance proof: inclusion iff current seqno passed the signed one. */
    fun fromSeqno(signedSeqno: Long, currentSeqno: Long): TonConfirmation =
        if (currentSeqno > signedSeqno) {
            TonConfirmation(TonTxState.CONFIRMED, null, 1L)
        } else {
            TonConfirmation(TonTxState.PENDING, null, 0L)
        }
}

class TonConfirmationReader(
    private val service: TonService = TonService(),
    private val fetchMessageTransaction: suspend (String) -> TonConfirmation? =
        { messageHash -> defaultFetch(messageHash) },
    private val readSeqno: suspend (String) -> Long =
        { address -> service.seqno(address) },
) {

    /**
     * One status read for a broadcast message. Indexer
     * first (it carries the failure verdict); the seqno
     * proof is the fallback when the indexer has no record
     * yet or cannot answer. UNKNOWN only when both fail.
     */
    suspend fun status(
        messageHash: String,
        fromAddress: String,
        signedSeqno: Long,
    ): TonConfirmation {
        val indexed = runCatching { fetchMessageTransaction(messageHash) }
            .getOrNull()
        if (indexed != null && indexed.state != TonTxState.PENDING) return indexed
        val bySeqno = runCatching { readSeqno(fromAddress) }.getOrNull()
            ?.let { TonConfirmationParses.fromSeqno(signedSeqno, it) }
        if (bySeqno != null && bySeqno.state == TonTxState.CONFIRMED) return bySeqno
        if (indexed != null) return indexed
        if (bySeqno != null) return bySeqno
        return TonConfirmation(TonTxState.UNKNOWN, null, null)
    }

    /**
     * Polls [status] until CONFIRMED/FAILED or the attempt
     * budget runs out (returning the last PENDING/UNKNOWN).
     * [sleeper] is injectable so unit tests never wait.
     */
    suspend fun poll(
        messageHash: String,
        fromAddress: String,
        signedSeqno: Long,
        maxAttempts: Int = 30,
        delayMillis: Long = 2_000L,
        sleeper: suspend (Long) -> Unit = { delay(it) },
    ): TonConfirmation {
        require(maxAttempts >= 1) { "TON poll needs at least one attempt" }
        var last = TonConfirmation(TonTxState.UNKNOWN, null, null)
        repeat(maxAttempts) { attempt ->
            last = status(messageHash, fromAddress, signedSeqno)
            if (last.state == TonTxState.CONFIRMED ||
                last.state == TonTxState.FAILED
            ) {
                return last
            }
            if (attempt < maxAttempts - 1) sleeper(delayMillis)
        }
        return last
    }

    companion object {
        private suspend fun defaultFetch(messageHash: String): TonConfirmation? {
            val text = try {
                NonEvmHttp.getText(
                    "${TonEndpoints.TONAPI}/blockchain/messages/$messageHash/transaction",
                )
            } catch (e: IllegalStateException) {
                // 404 = not included yet; anything else is a
                // failed read the seqno fallback may cover.
                if (e.message?.startsWith("HTTP 404") == true) return null
                throw e
            }
            return TonConfirmationParses.parseMessageTransaction(
                NonEvmHttp.parse(text).jsonObject,
            )
        }
    }
}
