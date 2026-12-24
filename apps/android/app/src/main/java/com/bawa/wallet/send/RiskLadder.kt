package com.bawa.wallet.send

/**
 * G13 (GPT-03 §3): the four-level risk ladder as the single
 * presentation standard for every warning the wallet shows.
 *
 *  - [RiskLevel.NONE] — nothing to say. No banner, and never a
 *    "Safe" badge: absence of a detected problem is not a
 *    safety guarantee.
 *  - [RiskLevel.NOTE] — a muted inline row beside the detail it
 *    qualifies. No friction.
 *  - [RiskLevel.WARNING] — an amber/danger callout naming the
 *    subject and the rule that fired. Proceeding is possible;
 *    material risk additionally requires the gate's own
 *    consequence-specific acknowledgement (the B17 gates own
 *    their acknowledgements — the ladder never adds or removes
 *    one).
 *  - [RiskLevel.HARD_STOP] — a full-screen takeover with NO
 *    proceed path at all. Reserved for blocks that truly have
 *    none (the ≥50% FORBIDDEN price-impact block; a
 *    known-malicious destination if one is ever sourced). The
 *    defining rule: a presentation with any proceed path is at
 *    most WARNING, however red it is — and a check that merely
 *    could not run never escalates past WARNING (absence of
 *    evidence is not evidence of malice).
 *
 * This object only classifies shipped signals onto rungs. Gate
 * logic, thresholds and every B17-pinned string live where
 * they always have (SafetyGates, TokenScreen, SendService).
 */
enum class RiskLevel { NONE, NOTE, WARNING, HARD_STOP }

object RiskLadder {

    /** A completed safety screen's rung. */
    fun forScreen(result: ScreenResult): RiskLevel = when {
        // A permanently failed check is a failed check, not a
        // pass — it presents as a warning with the gate's
        // acknowledgement, never as a hard stop: the user may
        // still proceed past it by the B17 rule.
        result.failure == FailureKind.PERMANENT -> RiskLevel.WARNING
        result.level == ScreenLevel.DANGER -> RiskLevel.WARNING
        result.level == ScreenLevel.CAUTION -> RiskLevel.WARNING
        // A check that could not be reached at all is a note:
        // the user is told it did not run, nothing more.
        result.failure == FailureKind.TRANSIENT -> RiskLevel.NOTE
        result.level == ScreenLevel.UNAVAILABLE -> RiskLevel.NOTE
        else -> RiskLevel.NONE
    }

    /** The recipient token-contract probe (B17): a warning with
     *  its acknowledgement gate, so WARNING — it has a proceed
     *  path by design. */
    fun forProbe(result: RecipientProbeResult): RiskLevel = when (result) {
        is RecipientProbeResult.TokenContract -> RiskLevel.WARNING
        RecipientProbeResult.NotTokenContract -> RiskLevel.NONE
        RecipientProbeResult.Unavailable -> RiskLevel.NOTE
    }

    /** Edge's fee-share rule: warn-only, never gates — WARNING
     *  presentation beside the fee, never scam styling. */
    fun forFeeShare(warns: Boolean): RiskLevel =
        if (warns) RiskLevel.WARNING else RiskLevel.NONE
}
