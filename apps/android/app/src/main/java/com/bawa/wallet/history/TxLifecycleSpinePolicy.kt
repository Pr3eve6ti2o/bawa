package com.bawa.wallet.history

/**
 * DS-6 (mapping S14, the batch's TREATMENT item): the
 * transaction detail's lifecycle step spine — Aceternity's
 * Timeline translated as a vertical step list: Broadcast →
 * Pending → Confirmed, or the terminal failure step.
 *
 * The spine is a PRESENTATION of the detail's existing
 * finality outputs — the history item's recorded status and
 * pending flag, the exact two inputs the detail's status word
 * (Activity's statusOf) and [RevertedFeePolicy] already
 * classify by. It adds no finality class, computes no new
 * state, and touches nothing in the frozen TxFinality
 * machine (which governs the result screen, not this
 * surface): a pending item sits at Pending (PR-6's Stuck is a
 * presentation of pending, not a class, so the spine does not
 * branch on it), an "ok" item has walked the whole spine, and
 * a mined non-"ok" item terminates at Failed — the taxonomy's
 * failure class, in the detail's own status word.
 */
object TxLifecycleSpinePolicy {

    enum class StepState { DONE, CURRENT, UPCOMING, FAILED }

    data class Step(val label: String, val state: StepState)

    const val BROADCAST = "Broadcast"
    const val PENDING = "Pending"
    const val CONFIRMED = "Confirmed"
    const val FAILED = "Failed"

    /**
     * The spine for one history item, under the feed's own
     * status rule: pending / "ok" / anything else (mined and
     * failed; a blank status claims nothing and reads as "ok",
     * the parser's own default — see [RevertedFeePolicy]).
     */
    fun steps(pending: Boolean, status: String): List<Step> = when {
        pending -> listOf(
            Step(BROADCAST, StepState.DONE),
            Step(PENDING, StepState.CURRENT),
            Step(CONFIRMED, StepState.UPCOMING),
        )
        status.isBlank() || status.equals("ok", ignoreCase = true) -> listOf(
            Step(BROADCAST, StepState.DONE),
            Step(PENDING, StepState.DONE),
            Step(CONFIRMED, StepState.DONE),
        )
        else -> listOf(
            Step(BROADCAST, StepState.DONE),
            Step(FAILED, StepState.FAILED),
        )
    }
}
