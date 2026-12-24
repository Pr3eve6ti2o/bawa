package com.bawa.wallet.ui

/**
 * B7-02: the unlock lockout deadline, as a pure decision.
 *
 * AUD-097 moved the failure counter + 30-second pause into
 * prefs so Activity recreation could not reset them, but the
 * deadline was wall-clock only: moving the device clock
 * forward 30 s skipped the pause entirely. The deadline is
 * now stored on both clocks and judged here:
 *
 * - Same boot (the normal case): the monotonic
 *   `elapsedRealtime` leg decides. It cannot be moved by
 *   changing the device clock in either direction, so a
 *   forward jump no longer skips the pause and a backward
 *   jump no longer stretches it.
 * - Reboot, or a legacy record written before the monotonic
 *   leg existed ([elapsedUntilMillis] absent): the wall-clock
 *   leg decides. A reboot is detected, not assumed — within
 *   one boot `elapsedNow` can never be before the moment the
 *   lockout was set (`elapsedUntil - DURATION`), so
 *   `elapsedNow` earlier than that means the monotonic clock
 *   restarted (or the stored value is corrupt) and its leg
 *   must not be trusted. This also stops a long-expired
 *   lockout from resurrecting for 30 s after every reboot.
 * - Either leg is capped at [DURATION_MILLIS]: no stored
 *   value, however corrupt or clock-shifted, can lock the
 *   user out for longer than the one pause the copy promises.
 *
 * The numbers are unchanged: 5 failures, 30 seconds.
 */
object UnlockLockoutPolicy {

    const val DURATION_MILLIS: Long = 30_000L
    const val MAX_FAILURES: Int = 5

    /**
     * Milliseconds of pause left. [wallUntilMillis] /
     * [elapsedUntilMillis] are the stored deadlines (0 =
     * absent); [wallNowMillis] / [elapsedNowMillis] are the
     * two clocks read at the same moment.
     */
    fun remainingMillis(
        wallUntilMillis: Long,
        elapsedUntilMillis: Long,
        wallNowMillis: Long,
        elapsedNowMillis: Long,
    ): Long {
        val elapsedLegUsable = elapsedUntilMillis > 0L &&
            elapsedNowMillis >= elapsedUntilMillis - DURATION_MILLIS
        val remaining = if (elapsedLegUsable) {
            elapsedUntilMillis - elapsedNowMillis
        } else {
            wallUntilMillis - wallNowMillis
        }
        return remaining.coerceIn(0L, DURATION_MILLIS)
    }
}
