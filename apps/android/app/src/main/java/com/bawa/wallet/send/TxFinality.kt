package com.bawa.wallet.send

import java.math.BigInteger

/**
 * G4 — the six-state finality contract (GPT-03 §7, adopted
 * verbatim; thresholds per the gap audit's §3.7 resolution).
 *
 * A broadcast acknowledgement, a local signature, or an explorer
 * "found" state NEVER earns Confirmed: the state becomes
 * CONFIRMED only when a receipt proves the transaction executed
 * successfully (status 1) with at least one confirmation AND
 * the on-chain transaction matches the payment the user
 * reviewed (recipient, value, calldata). A mined transaction
 * that cannot be matched to the reviewed payment is
 * NOT_VERIFIED — not confirmed, and not safe to resend. FAILED
 * requires proof: a definitive rejection / proven
 * non-submission, or a receipt proving execution failed. A
 * timeout is never proof — it is CHECKING_SUBMISSION.
 */
enum class TxFinalityState {
    SUBMITTING, CHECKING_SUBMISSION, PENDING, CONFIRMED, NOT_VERIFIED, FAILED,
}

/** Everything the wallet has actually observed about one attempt. */
data class TxObservation(
    /** The broadcast hash, once the node has acknowledged one. */
    val hash: String? = null,
    /** The broadcast call timed out — the payment may or may not have been received. */
    val broadcastTimedOut: Boolean = false,
    /** Receipt status: true = executed, false = reverted/failed, null = no receipt yet. */
    val receiptStatusOk: Boolean? = null,
    /** Confirmations at the latest read (0 while unmined). */
    val confirmations: Long = 0,
    /** Whether the on-chain tx matches the reviewed payment; null = not yet checkable. */
    val paymentMatches: Boolean? = null,
    /** Definitive proof the attempt can never settle (pre-handoff failure, rejection). */
    val provenNotSubmitted: Boolean = false,
)

object TxFinalityPolicy {

    fun decide(o: TxObservation): TxFinalityState = when {
        // Proof beats everything: the attempt can never settle.
        o.provenNotSubmitted -> TxFinalityState.FAILED
        // A receipt proving execution failed is chain evidence.
        o.receiptStatusOk == false -> TxFinalityState.FAILED
        o.receiptStatusOk == true && o.paymentMatches == false ->
            TxFinalityState.NOT_VERIFIED
        o.receiptStatusOk == true && o.paymentMatches == true && o.confirmations >= 1 ->
            TxFinalityState.CONFIRMED
        // Mined but not yet matchable / unconfirmed, or simply
        // acknowledged and still waiting: pending, honestly.
        o.receiptStatusOk == true -> TxFinalityState.PENDING
        o.hash != null -> TxFinalityState.PENDING
        o.broadcastTimedOut -> TxFinalityState.CHECKING_SUBMISSION
        else -> TxFinalityState.SUBMITTING
    }

    /** Terminal states stop the result screen's polling. */
    fun isTerminal(state: TxFinalityState): Boolean =
        state == TxFinalityState.CONFIRMED ||
            state == TxFinalityState.NOT_VERIFIED ||
            state == TxFinalityState.FAILED

    fun headline(state: TxFinalityState): String = when (state) {
        TxFinalityState.SUBMITTING -> "Submitting payment…"
        TxFinalityState.CHECKING_SUBMISSION -> "Checking submission"
        TxFinalityState.PENDING -> "Payment pending"
        TxFinalityState.CONFIRMED -> "Payment confirmed"
        TxFinalityState.NOT_VERIFIED -> "Payment not verified"
        TxFinalityState.FAILED -> "Payment failed"
    }

    fun supportingLine(state: TxFinalityState, networkName: String): String = when (state) {
        TxFinalityState.SUBMITTING -> "Submitting to $networkName…"
        TxFinalityState.CHECKING_SUBMISSION ->
            "We couldn't tell if the network received this payment. Don't send it again yet."
        TxFinalityState.PENDING -> "Submitted to $networkName. Waiting for confirmation."
        TxFinalityState.CONFIRMED -> "Confirmed on $networkName."
        TxFinalityState.NOT_VERIFIED -> "Don't send it again yet."
        TxFinalityState.FAILED -> "The payment didn't go through."
    }

    /**
     * The reviewed-payment match: the on-chain transaction must
     * be the payment the user reviewed — same destination, same
     * value, same calldata. Returns null when the node's
     * transaction record is not available yet (unmatchable is
     * not a mismatch).
     */
    fun matchesReviewed(
        txTo: String?,
        txValue: BigInteger?,
        txInput: String?,
        expectedTo: String,
        expectedValue: BigInteger,
        expectedDataHex: String,
    ): Boolean? {
        if (txTo == null || txValue == null) return null
        val input = normalizeData(txInput)
        val expected = normalizeData(expectedDataHex)
        return txTo.equals(expectedTo, ignoreCase = true) &&
            txValue == expectedValue &&
            input == expected
    }

    private fun normalizeData(data: String?): String {
        val raw = (data ?: "0x").trim().lowercase()
        return if (raw.startsWith("0x")) raw else "0x$raw"
    }
}
