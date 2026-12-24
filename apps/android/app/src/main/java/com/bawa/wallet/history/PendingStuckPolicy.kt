package com.bawa.wallet.history

import com.bawa.wallet.send.FeeTier

/**
 * PR-6 (pipeline plan 4.3 + 4.7): the named STUCK state for a
 * pending transaction that has waited far beyond what its fee
 * tier promised. "Stuck" is a PRESENTATION state over the
 * existing pending intent — it is not a new finality class:
 * TxFinality (frozen) still owns what a transaction IS, and a
 * stuck intent is still pending, still tracked, and still
 * offered the shipped speed-up / attempt-cancel actions
 * (ReplacementPolicy) exactly as before.
 *
 * Inputs are the two facts the plan names: the intent's age
 * (now − broadcast instant; the G18 pending-intent record
 * carries the instant) and the fee tier the user selected.
 *
 * Thresholds, by the tier's own shipped promise (Send.kt's
 * fee-tier labels): FAST is sold as speed — still waiting
 * after 30 minutes is stuck by that promise. NORMAL is the
 * ordinary wait — an hour. SLOW is explicitly sold as "may
 * get stuck", the patience deal — four hours before the app
 * calls it stuck. An unknown tier (null) is judged as NORMAL.
 *
 * Recorded deviation from the plan's letter: shipped pending
 * intents record only the hash and the broadcast instant
 * (notePendingHash) — no per-intent tier record exists, so the
 * Activity wiring passes null today and every intent is judged
 * at the NORMAL threshold. The tier input stands so a future
 * tier record slots in without a policy change; nothing about
 * the current presentation waits on it.
 *
 * The cause line (4.7) is worded as a likelihood, never a
 * certainty: the app cannot know why a transaction waits, and
 * the one cause that dominates in practice — and the only one
 * the user can act on, through the shipped speed-up — is the
 * fee.
 */
object PendingStuckPolicy {

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    /** The status word the row and the detail show. */
    const val WORD = "Stuck"

    /** The one cause line, likelihood-worded (plan 4.7). */
    const val CAUSE_LINE = "Likely the network fee — too low for current conditions."

    fun thresholdMillis(tier: FeeTier?): Long = when (tier) {
        FeeTier.SLOW -> 4 * HOUR
        FeeTier.FAST -> 30 * MINUTE
        FeeTier.NORMAL, null -> HOUR
    }

    /**
     * True when the intent has been pending at least its
     * tier's threshold. An intent with no recorded instant
     * (hashes noted before the G18 record existed) is never
     * labelled stuck — its age is unknown, and an unknown age
     * is not evidence.
     */
    fun isStuck(sinceMillis: Long?, nowMillis: Long, tier: FeeTier?): Boolean {
        val since = sinceMillis ?: return false
        val age = (nowMillis - since).coerceAtLeast(0L)
        return age >= thresholdMillis(tier)
    }

    /** The cause line when stuck, else null — the surface
     *  renders the pair (word + line) or neither. */
    fun causeLine(sinceMillis: Long?, nowMillis: Long, tier: FeeTier?): String? =
        if (isStuck(sinceMillis, nowMillis, tier)) CAUSE_LINE else null
}
