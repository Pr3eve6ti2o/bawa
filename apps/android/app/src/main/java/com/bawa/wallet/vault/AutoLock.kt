package com.bawa.wallet.vault

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Auto-lock timer: locks the vault after [timeoutMillis] of inactivity.
 * Call [onActivity] on user interaction to reset the countdown.
 * Default 1 minute (SPEC.md: "Auto-lock: 1 min default, configurable" —
 * RECHECK F3 aligned the shipped 2-minute default to the spec); user-configurable in Settings (B11).
 *
 * S5 adds the "Immediately" option (a stored value of 0 minutes).
 * A zero timeout is NOT a zero-length countdown: arming `delay(0)`
 * would lock the vault the moment it is unlocked and after every
 * interaction. Instead, a zero timeout means there is no inactivity
 * countdown at all — the vault locks when the app leaves the
 * foreground, signalled through [onBackgrounded]. The lock itself
 * is the same [Vault.lock] call the countdown performs; there is
 * exactly one lock path.
 *
 * Fix-all Batch D (BH-004/BH-104/BH-201/BH-301/BH-118):
 * - [reconfigure] applies a Settings change to the RUNNING timer
 *   at once (the old code only read the pref at unlock, so
 *   "Immediately" silently did nothing until the next unlock).
 * - [onWarning] fires [warningLeadMillis] before a timed lock so
 *   the UI can warn instead of destroying in-progress work
 *   without notice; any interaction re-arms and cancels it.
 * - [onLocked] fires synchronously after [Vault.lock] so the
 *   gate flips in the same frame — the old 2 s polling loop left
 *   the unlocked UI rendered and interactive over a locked vault.
 * - The inactivity deadline is also kept on the wall clock
 *   ([lastActivityAtMillis]); [checkDeadlineOnResume] locks at
 *   once when a frozen/snapshotted process resumes past its
 *   deadline, instead of waiting for a coroutine delay that was
 *   frozen with it.
 */
class AutoLock(
    private val vault: Vault,
    private val scope: CoroutineScope,
    timeoutMillis: Long = DEFAULT_TIMEOUT_MS,
    private val onWarning: ((leadMillis: Long) -> Unit)? = null,
    private val onLocked: (() -> Unit)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** The live timeout; [reconfigure] replaces it in place. */
    var timeoutMillis: Long = timeoutMillis
        private set

    private var job: Job? = null

    /** Wall-clock time of the last interaction (or unlock/reconfigure). */
    var lastActivityAtMillis: Long = 0L
        private set

    fun onActivity() {
        lastActivityAtMillis = clock()
        arm()
    }

    /**
     * Applies a new timeout to the running timer immediately.
     * The countdown restarts from now under the new value: a
     * shorter timeout never locks retroactively mid-tap, and
     * "Immediately" (0) arms the background lock from this
     * moment — the next time the app leaves the foreground it
     * locks, without waiting for a re-unlock.
     */
    fun reconfigure(newTimeoutMillis: Long) {
        timeoutMillis = newTimeoutMillis.coerceAtLeast(0L)
        onActivity()
    }

    private fun arm() {
        job?.cancel()
        job = null
        // "Immediately": no countdown to arm (see class doc).
        if (timeoutMillis <= 0L) return
        val total = timeoutMillis
        val lead = warningLeadMillis(total)
        job = scope.launch {
            if (lead > 0L && lead < total) {
                delay(total - lead)
                onWarning?.invoke(lead)
                delay(lead)
            } else {
                delay(total)
            }
            lockNow()
        }
    }

    /**
     * The app left the foreground. Only the "Immediately" option
     * acts on this: timed options keep their inactivity countdown
     * exactly as before (it keeps running while backgrounded, so a
     * timed wallet still locks on schedule).
     */
    fun onBackgrounded() {
        if (timeoutMillis > 0L) return
        job?.cancel()
        job = null
        lockNow()
    }

    /**
     * BH-301/BH-118: the app returned to the foreground. A timed
     * wallet whose inactivity deadline passed while the process
     * was frozen (OEM freezer, snapshot restore, long doze) locks
     * NOW, synchronously, before the resumed frame can show the
     * unlocked UI. Returns true when it locked. "Immediately"
     * needs no resume check: [onBackgrounded] already locked.
     */
    fun checkDeadlineOnResume(): Boolean {
        if (timeoutMillis <= 0L) return false
        if (lastActivityAtMillis <= 0L) return false
        if (clock() - lastActivityAtMillis < timeoutMillis) return false
        job?.cancel()
        job = null
        lockNow()
        return true
    }

    private fun lockNow() {
        vault.lock()
        onLocked?.invoke()
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 1 * 60 * 1000L

        /** Prefs key holding the user's choice, in minutes. */
        const val PREF_KEY_MINUTES = "autolock_minutes"

        /**
         * Choice applied when [PREF_KEY_MINUTES] is absent. A stored
         * 0 is a real choice ("Immediately"), never "unset": both
         * read sites use `getInt(PREF_KEY_MINUTES, DEFAULT_MINUTES)`,
         * whose default applies only when the key is missing.
         */
        const val DEFAULT_MINUTES = 1

        /** Stored minutes → countdown length. Non-positive clamps to 0 ("Immediately"). */
        fun timeoutMillisForMinutes(minutes: Int): Long = minutes.coerceAtLeast(0) * 60_000L

        /** True when the stored value means "lock as soon as the app leaves the foreground". */
        fun locksOnBackground(minutes: Int): Boolean = minutes <= 0

        /** Longest warning lead: 15 s before a timed lock. */
        const val MAX_WARNING_LEAD_MS = 15_000L

        /**
         * How long before a timed lock the warning fires: a
         * quarter of the timeout, capped at [MAX_WARNING_LEAD_MS]
         * (1 min → 15 s, 30 min → 15 s). Zero for "Immediately"
         * (no countdown, nothing to warn about) and for timeouts
         * too short to split.
         */
        fun warningLeadMillis(timeoutMillis: Long): Long =
            if (timeoutMillis <= 0L) 0L
            else minOf(MAX_WARNING_LEAD_MS, timeoutMillis / 4)
    }
}
