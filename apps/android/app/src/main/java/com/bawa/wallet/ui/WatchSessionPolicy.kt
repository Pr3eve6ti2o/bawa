package com.bawa.wallet.ui

/**
 * GP-C (§3.2): the watch-only session's admission decisions.
 *
 * A user who only wants to watch an address must not be
 * forced through vault creation to reach a feature that
 * needs no keys (GP-1). These are the pure decisions the
 * ViewModel's gate wiring follows; the session itself is
 * scoped by the existing G31 machinery — the watch selection
 * drives the address, and every signing funnel already
 * refuses via WatchOnlyAccountException while watching.
 * This policy only decides WHICH top-level state the app is
 * in, never what a state may do.
 */
object WatchSessionPolicy {

    /**
     * Cold-start admission. A vault always wins: it locks.
     * Without a vault, a persisted watch list admits the
     * watch-only session directly — startup never demands a
     * vault that doesn't exist, and never strands the user
     * on an unlock screen for one. Neither fact alone is
     * the plain doorway.
     */
    fun initialGate(vaultExists: Boolean, hasWatchAccounts: Boolean): Gate = when {
        vaultExists -> Gate.LOCKED
        hasWatchAccounts -> Gate.WATCH
        else -> Gate.NEEDS_WALLET
    }

    /**
     * A successful watch add admits the session it created —
     * but only from the doorway without a vault. Adds inside
     * an unlocked (or already-watch) session change nothing:
     * the G31 selection switch already ran.
     */
    fun gateAfterWatchAdded(current: Gate, vaultExists: Boolean): Gate =
        if (current == Gate.NEEDS_WALLET && !vaultExists) Gate.WATCH else current

    /**
     * Locking a watch session cannot land on the unlock
     * screen — there is no vault to unlock. It exits to the
     * doorway, where create/import live (and where the watch
     * entry can resume the session). Any other lock without
     * a vault lands on the doorway for the same reason.
     */
    fun gateAfterLock(current: Gate, vaultExists: Boolean): Gate = when {
        current == Gate.WATCH -> Gate.NEEDS_WALLET
        vaultExists -> Gate.LOCKED
        else -> Gate.NEEDS_WALLET
    }

    /**
     * The session-level statement of the funnel rule: signing
     * needs an unlocked vault AND no active watch selection.
     * A watch session never satisfies the first half; an
     * unlocked session watching an address never satisfies
     * the second. (The funnels enforce this per call via
     * requireSignable; this is the same rule at gate level,
     * pinned so the two cannot drift.)
     */
    fun signingAllowed(gate: Gate, watching: Boolean): Boolean =
        gate == Gate.UNLOCKED && !watching

    /**
     * NFT-TOUR D7: cold start with the password switch OFF
     * opens directly — no Welcome-back screen demanding a
     * tap for a password the user turned off. Only the
     * first unlock screen of a process may auto-open
     * ([alreadyAttempted] is the ViewModel's consume-once
     * flag): a manual Lock or an auto-lock later in the
     * same process stays locked until the user taps Open,
     * and a password-required vault never auto-opens.
     * The credential is unchanged — the same device-wrapped
     * password the Open button unwraps; on failure the
     * unlock screen falls back to Open/password as before.
     */
    fun autoOpenNoPassword(
        gate: Gate,
        passwordRequired: Boolean,
        alreadyAttempted: Boolean,
    ): Boolean =
        gate == Gate.LOCKED && !passwordRequired && !alreadyAttempted
}
