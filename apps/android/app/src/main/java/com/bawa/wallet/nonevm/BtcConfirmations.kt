package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One esplora transaction-status read (mempool.space /tx). */
data class BtcTxStatus(
    val confirmed: Boolean,
    /** The block the transaction was mined in; null while unconfirmed. */
    val blockHeight: Long?,
)

/**
 * PR-6 (pipeline plan 4.9): Bitcoin confirmation counts,
 * computed honestly from the esplora data the NonEvm track
 * already reads. Confirmations are a derived figure —
 * tip − block + 1 — and every input the derivation lacks
 * yields NO figure (null), never a guess: an unconfirmed
 * transaction has exactly 0, a confirmed one whose tip read
 * failed has an unknown count, and a response without a
 * status block is not evidence of anything.
 *
 * Recorded deviation from the plan's letter: the plan scopes
 * this to a "NonEvm transaction detail" surface — the shipped
 * NonEvm track has none (its surfaces are the asset detail
 * and the send forms; a BTC send ends at the broadcast
 * outcome inside BtcSendForm). The line therefore lives on
 * that broadcast outcome, the one shipped surface where a
 * BTC transaction's state is presented, fed by BtcService's
 * new tx-status + tip reads. Building a whole BTC history /
 * detail surface is outside PR-6's scope.
 */
object BtcConfirmations {

    /** Parses esplora's /tx status block. A response with no
     *  status object parses to null — not to "unconfirmed". */
    fun parseStatus(root: JsonObject): BtcTxStatus? {
        val status = runCatching { root["status"]?.jsonObject }.getOrNull() ?: return null
        val confirmed = status["confirmed"]?.jsonPrimitive?.content?.toBooleanStrictOrNull()
            ?: return null
        return BtcTxStatus(
            confirmed = confirmed,
            blockHeight = status["block_height"]?.jsonPrimitive?.content?.toLongOrNull(),
        )
    }

    /**
     * The confirmation count, or null when it cannot be
     * derived: unconfirmed is a real 0; confirmed without a
     * block height, or without a tip height to measure
     * against, is unknown. A tip below the block (a stale or
     * racing read) clamps to 1 — the block exists, so the
     * transaction has at least its own confirmation.
     */
    fun count(status: BtcTxStatus, tipHeight: Long?): Long? = when {
        !status.confirmed -> 0L
        status.blockHeight == null || tipHeight == null -> null
        else -> maxOf(1L, tipHeight - status.blockHeight + 1)
    }

    /**
     * The one line the surface shows, or null for no line
     * (unknown count). The ≈6 explanation rides with the
     * count (plan 4.9): below six the line says what the
     * usual settled rule is; at six and above it says the
     * rule is met — the count itself is the figure, the
     * rule is context, in one line.
     */
    fun line(count: Long?): String? = when {
        count == null -> null
        count == 0L -> "Unconfirmed — in the mempool, waiting for a block."
        count == 1L -> "1 confirmation — around 6 is usually treated as settled."
        count < 6L -> "$count confirmations — around 6 is usually treated as settled."
        else -> "$count confirmations — settled by the usual 6-confirmation rule."
    }

    /**
     * DS-6 (mapping S26): the confirmations line's bar form —
     * COSS's Progress translation. The same count against the
     * same ≈6 rule the line words: fill = count ÷ 6, clamped
     * at full once the rule is met. An unknown count (null)
     * earns NO bar — the bar visualises the derived figure,
     * never a guess at it; an unconfirmed transaction's real
     * 0 fills nothing.
     */
    fun barFraction(count: Long?): Float? = when {
        count == null -> null
        count <= 0L -> 0f
        count >= 6L -> 1f
        else -> count.toFloat() / 6f
    }
}
