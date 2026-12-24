package com.bawa.wallet.send

import com.bawa.wallet.LocalizedLine
import com.bawa.wallet.R

/**
 * QA-002: how a send-pipeline failure is PRESENTED. The
 * pipeline's exceptions carry node-supplied text — raw JSON
 * error bodies, endpoint URLs, wei integers — which is
 * diagnostics, not user copy: before this policy, a prepare
 * failure dumped that text verbatim onto the send form and
 * the batch review, and an insufficient-funds failure inside
 * an estimateGas error was labelled "Simulation failed
 * (transaction would revert)", which is the wrong fact.
 *
 * This policy classifies the raw text (the taxonomy step)
 * and returns the plain-language line for the class (the
 * presentation step) as a [LocalizedLine] resource (SA-01
 * batch 13; the caller resolves it in the current locale).
 * The blocking behaviour is untouched —
 * every failure still blocks; only its wording is mapped.
 * The raw text stays in the exception for diagnostics.
 *
 * Classification order is load-bearing:
 * 1. insufficient funds FIRST — it hides inside transport
 *    wrappers ("all RPC endpoints failed … insufficient
 *    funds …") and inside the simulation prefix, and it
 *    must never be reported as a revert;
 * 2. a revert the node actually reported;
 * 3. transport failure (no verdict was reached);
 * 4. the wallet's own plain-language refusals pass through
 *    ONLY by allowlist prefix (LAUNCH inversion — the old
 *    denylist leaked raw provider text);
 * 5. anything else is UNKNOWN and gets the generic line.
 */
enum class SendErrorKind {
    INSUFFICIENT_FUNDS,
    REVERTED,
    UNREACHABLE,
    REFUSED,
    UNKNOWN,
}

object SendErrorPresentation {

    private val RAW_MARKERS = listOf(
        "http://", "https://", "{", "}", "RPC error", " wei", "wei.",
    )

    private val TRANSPORT_MARKERS = listOf(
        "all RPC endpoints failed",
        "Unable to resolve host",
        "failed to connect",
        "connection reset",
        "network is unreachable",
        "timeout",
        "timed out",
        // LAUNCH: indexer/provider failures are transport,
        // never user copy (Blockscout HTTP 403, LI.FI HTTP
        // 429, Jupiter/Kyber upstream text, SSL/DNS).
        "blockscout http",
        "http 4",
        "http 5",
        "sslhandshake",
        "unable to resolve",
        "no address associated",
    )

    // LAUNCH allowlist inversion: passthrough ONLY for
    // wallet-authored refusal copy, proven by prefix — the
    // old denylist let any raw string without markers
    // through verbatim (Cosmos/TON/Tron rejection bodies,
    // "not a Cosmos kind", quote mismatches, parse errors).
    private val AUTHORED_PREFIXES = listOf(
        "Recipient address is invalid",
        "The zero address can't receive funds",
        "Sender address is invalid",
        "Send amount cannot be negative",
        "Watch-only account",
        "This transfer was blocked",
        "The maximum can't be calculated",
        "Wallet locked.",
        "Enter a valid amount.",
        "Amount must be above zero.",
        "Recipient is not a valid address",
        "ENS name has no address record.",
        "SPACE ID name has no address record.",
        "Not a SPACE ID name.",
        "The domain is malformed",
        "No route could be quoted.",
        "This swap",
        "This quote can't be used safely",
        "This account can't sign",
        "Complete the extra check",
        "Swaps aren't available",
        "This address is for chain",
        "The recipient",
        "The address before",
        "The chain qualifier",
        "The chain id",
        "Only the eip155",
        "Enter a recipient.",
    )

    private val REJECTED_MARKERS = listOf(
        "broadcast rejected",
        "rpc rejected",
        "rejected by",
        "out of gas",
        "sequence mismatch",
    )

    fun kindOf(raw: String?): SendErrorKind {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return SendErrorKind.UNKNOWN
        if (text.contains("insufficient funds", ignoreCase = true) ||
            text.startsWith("Insufficient balance")
        ) {
            return SendErrorKind.INSUFFICIENT_FUNDS
        }
        if (text.contains("revert", ignoreCase = true) ||
            text.startsWith("Simulation failed") ||
            REJECTED_MARKERS.any { text.contains(it, ignoreCase = true) }
        ) {
            return SendErrorKind.REVERTED
        }
        if (TRANSPORT_MARKERS.any { text.contains(it, ignoreCase = true) }) {
            return SendErrorKind.UNREACHABLE
        }
        if (RAW_MARKERS.none { text.contains(it) } &&
            AUTHORED_PREFIXES.any { text.startsWith(it) }
        ) {
            return SendErrorKind.REFUSED
        }
        return SendErrorKind.UNKNOWN
    }

    /** The line for a failure while PREPARING (nothing signed yet). */
    fun prepareLine(raw: String?, nativeSymbol: String): LocalizedLine {
        // SA-06: classify the trimmed text once and render
        // that same value for REFUSED — no force-unwrap on a
        // contract the compiler cannot see. kindOf trims
        // internally, so classification is unchanged.
        val text = raw?.trim().orEmpty()
        return when (kindOf(text)) {
            SendErrorKind.INSUFFICIENT_FUNDS -> LocalizedLine.Resource(
                R.string.send_error_insufficient_funds, listOf(nativeSymbol),
            )
            SendErrorKind.REVERTED ->
                LocalizedLine.Resource(R.string.send_error_prepare_reverted)
            SendErrorKind.UNREACHABLE ->
                LocalizedLine.Resource(R.string.send_error_prepare_unreachable)
            // REFUSED passes the wallet-authored refusal text
            // through verbatim: its prefixes are classification
            // keys, preserved as-is (not policy display copy).
            SendErrorKind.REFUSED -> LocalizedLine.Authored(text)
            SendErrorKind.UNKNOWN ->
                LocalizedLine.Resource(R.string.send_error_prepare_unknown)
        }
    }

    /**
     * The line for a failure while BROADCASTING (already signed).
     *
     * R2 (gap #4, outcome-unknown): a transport failure or an
     * unclassifiable error mid-broadcast does NOT prove the
     * transaction never reached the network — the request may
     * have landed and only the answer been lost. The old copy
     * claimed "was not broadcast", false certainty that invites
     * a double-send retry. Those two kinds now say the outcome
     * is unknown and name the safe next step. Definitive
     * refusals (insufficient funds, a node-reported revert,
     * the wallet's own pre-broadcast refusals) keep their
     * exact wording — for those, nothing was submitted.
     */
    fun broadcastLine(raw: String?, nativeSymbol: String): LocalizedLine {
        // SA-06: same single-trim shape as prepareLine.
        val text = raw?.trim().orEmpty()
        return when (kindOf(text)) {
            SendErrorKind.INSUFFICIENT_FUNDS -> LocalizedLine.Resource(
                R.string.send_error_insufficient_funds, listOf(nativeSymbol),
            )
            SendErrorKind.REVERTED ->
                LocalizedLine.Resource(R.string.send_error_broadcast_reverted)
            SendErrorKind.UNREACHABLE, SendErrorKind.UNKNOWN -> OUTCOME_UNKNOWN
            SendErrorKind.REFUSED -> LocalizedLine.Authored(text)
        }
    }

    /** Broadcast outcome unknown: check before any retry. */
    val OUTCOME_UNKNOWN: LocalizedLine =
        LocalizedLine.Resource(R.string.send_error_broadcast_outcome_unknown)
}
