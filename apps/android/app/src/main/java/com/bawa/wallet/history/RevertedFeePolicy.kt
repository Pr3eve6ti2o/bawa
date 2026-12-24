package com.bawa.wallet.history

/**
 * PR-6 (pipeline plan 4.2): the reverted transaction's fee
 * fact, stated once and shared by every surface that presents
 * a reverted outcome — the result screen's guidance (through
 * TxResultPresentation) and the Activity detail.
 *
 * A transaction the network recorded with a failed receipt was
 * MINED: its execution reverted, so the payment did not move —
 * and the network fee was charged anyway and is not refunded.
 * That is a chain fact about the reverted class, not a
 * possibility, so the copy states it in the past tense. (The
 * pre-PR-6 result guidance hedged it — "a network fee can
 * still be charged" — which understates what a failed receipt
 * proves; plan row 4.2 requires the definitive form.)
 *
 * The classification itself is NOT here: the result screen
 * classifies from its TxObservation (TxResultPresentation's
 * failure classes over the frozen TxFinality states) and the
 * Activity detail from the history item's recorded status.
 * This policy owns only the wording and the history-side
 * decision, so the two surfaces can never drift apart.
 */
object RevertedFeePolicy {

    /** The one fee-charged line, verbatim on both surfaces. */
    const val LINE =
        "You still paid the network fee for this transaction — it is not refunded, and none of the payment moved."

    /**
     * QA-007: the incoming direction's line. A failed INCOMING
     * transaction cost this wallet nothing — the sender paid
     * the fee — so the outgoing line's "you still paid" claim
     * is false there. Same facts (failed on-chain, nothing
     * moved), stated for the receiver. Additive: [LINE] is
     * unchanged and stays the outgoing wording everywhere.
     */
    const val INCOMING_LINE =
        "This transaction failed on-chain; no funds moved. The sender paid the network fee."

    /**
     * The Activity-side decision: a non-pending history item
     * whose recorded status is not Blockscout's "ok" was mined
     * and reverted (the feed's own status rule — see
     * Activity's statusOf: pending / ok / Failed). A pending
     * item has not been charged anything yet, and an "ok" item
     * moved its payment; neither earns the line. A blank status
     * claims nothing (the parser defaults a missing status to
     * "ok", so blank should not occur — it is treated as ok).
     */
    fun lineFor(pending: Boolean, status: String): String? = when {
        pending -> null
        status.isBlank() -> null
        status.equals("ok", ignoreCase = true) -> null
        else -> LINE
    }

    /**
     * JOB5-WAVE1A (F-01): the status-only form of the same
     * taxonomy, for corpus rows that carry no separate pending
     * flag (history entities encode a pending transaction as
     * status "pending" — see HistoryService's local pending
     * rows). A row is mined-and-failed only when its status is
     * a real, non-"ok" outcome: pending is not mined yet, a
     * blank status claims nothing and reads as "ok" (the
     * parser's own default), and the "ok" comparison is
     * case-insensitive. The accounting pipeline's
     * failed-broadcast correction gates on this predicate —
     * never on a raw `status != "ok"`, which treated every
     * pending transaction as reverted and deleted its journal
     * legs.
     */
    fun isMinedAndFailed(status: String): Boolean =
        status.isNotBlank() &&
            !status.equals("ok", ignoreCase = true) &&
            !status.equals("pending", ignoreCase = true)

    /**
     * QA-007: the direction-aware decision the Activity
     * detail uses. The eligibility rule is [lineFor]'s,
     * unchanged; the DIRECTION picks the wording — outgoing
     * keeps the pinned [LINE], incoming gets
     * [INCOMING_LINE].
     */
    fun lineFor(pending: Boolean, status: String, direction: Direction): String? {
        val eligible = lineFor(pending, status) != null
        if (!eligible) return null
        return if (direction == Direction.IN) INCOMING_LINE else LINE
    }
}
