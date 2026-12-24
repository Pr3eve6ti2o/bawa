package com.bawa.wallet.ui

/**
 * Batch 13 (Worker B): the reportFullyDrawn safe slice.
 *
 * Batch-12 perf named two gaps: no baseline profile (the
 * profileinstaller dependency + receiver are wired, but
 * baseline-prof.txt is a device-generated artefact — it is
 * never hand-written, and generating it is a macrobenchmark
 * device session, not a source edit) and no
 * reportFullyDrawn, so startup measurement stopped at first
 * frame with no fully-drawn signal. This policy is the
 * settle decision for the second gap; AppRoot feeds it to
 * ReportDrawnWhen. It is also the signal a future baseline
 * profile journey needs to know the startup surface is done.
 *
 * The honest settle point depends on the gate the cold start
 * lands on:
 * - LOCKED / NEEDS_WALLET: the unlock / onboarding surface
 *   IS the fully drawn initial display — it is static, with
 *   no async content still to land. Reporting there keeps
 *   the user's password-typing time out of the fully-drawn
 *   figure; waiting for Home would measure the user, not
 *   the app, and a user who never unlocks would never
 *   report at all.
 * - UNLOCKED / WATCH: Home is the initial display (a watch
 *   session cold-starts straight into it), so fully drawn
 *   means the first refresh has settled — figures landed or
 *   honestly failed — not the skeleton / Updating… paint.
 *   [refreshSettled] is "an attempt has completed" (a
 *   success stamp or a failure flag); a settled failure is
 *   a drawn state and reports, a refresh still in flight
 *   does not.
 *
 * Pure decision, JVM-pinned in ContinuationBatch13WorkerBTest.
 */
object FullyDrawnPolicy {

    fun shouldReport(
        gate: Gate,
        refreshing: Boolean,
        refreshSettled: Boolean,
    ): Boolean = when (gate) {
        Gate.LOCKED, Gate.NEEDS_WALLET -> true
        Gate.UNLOCKED, Gate.WATCH -> refreshSettled && !refreshing
    }
}
