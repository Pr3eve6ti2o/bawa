package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GP-C (§3.2): the watch-only session's admission decisions.
 * The rule set is small and total: a vault always locks at
 * startup; without one, a persisted watch list admits the
 * watch session; locking a watch session exits to the
 * doorway (never to an unlock screen for a vault that
 * doesn't exist); signing needs unlocked AND not watching.
 */
class WatchSessionPolicyTest {

    @Test
    fun vaultAlwaysLocksAtStartup() {
        assertEquals(Gate.LOCKED, WatchSessionPolicy.initialGate(vaultExists = true, hasWatchAccounts = true))
        assertEquals(Gate.LOCKED, WatchSessionPolicy.initialGate(vaultExists = true, hasWatchAccounts = false))
    }

    @Test
    fun watchListWithoutVaultAdmitsTheWatchSession() {
        assertEquals(Gate.WATCH, WatchSessionPolicy.initialGate(vaultExists = false, hasWatchAccounts = true))
    }

    @Test
    fun neitherFactIsThePlainDoorway() {
        assertEquals(Gate.NEEDS_WALLET, WatchSessionPolicy.initialGate(vaultExists = false, hasWatchAccounts = false))
    }

    @Test
    fun watchAddedFromTheDoorwayAdmitsTheSession() {
        assertEquals(
            Gate.WATCH,
            WatchSessionPolicy.gateAfterWatchAdded(Gate.NEEDS_WALLET, vaultExists = false),
        )
    }

    @Test
    fun watchAddedInsideASessionChangesNothing() {
        // The G31 selection switch already ran; the gate is
        // not the add's business outside the doorway.
        assertEquals(
            Gate.UNLOCKED,
            WatchSessionPolicy.gateAfterWatchAdded(Gate.UNLOCKED, vaultExists = true),
        )
        assertEquals(
            Gate.WATCH,
            WatchSessionPolicy.gateAfterWatchAdded(Gate.WATCH, vaultExists = false),
        )
        assertEquals(
            Gate.LOCKED,
            WatchSessionPolicy.gateAfterWatchAdded(Gate.LOCKED, vaultExists = true),
        )
    }

    @Test
    fun lockFromWatchExitsToTheDoorway() {
        assertEquals(
            Gate.NEEDS_WALLET,
            WatchSessionPolicy.gateAfterLock(Gate.WATCH, vaultExists = false),
        )
        assertEquals(
            Gate.NEEDS_WALLET,
            WatchSessionPolicy.gateAfterLock(Gate.WATCH, vaultExists = true),
        )
    }

    @Test
    fun lockWithAVaultLocks() {
        assertEquals(Gate.LOCKED, WatchSessionPolicy.gateAfterLock(Gate.UNLOCKED, vaultExists = true))
        assertEquals(Gate.LOCKED, WatchSessionPolicy.gateAfterLock(Gate.NEEDS_WALLET, vaultExists = true))
    }

    @Test
    fun lockWithoutAVaultNeverDemandsAnUnlock() {
        // No state may land on LOCKED when there is nothing
        // to unlock — the unlock screen would be a dead end.
        assertEquals(
            Gate.NEEDS_WALLET,
            WatchSessionPolicy.gateAfterLock(Gate.UNLOCKED, vaultExists = false),
        )
        assertEquals(
            Gate.NEEDS_WALLET,
            WatchSessionPolicy.gateAfterLock(Gate.NEEDS_WALLET, vaultExists = false),
        )
    }

    @Test
    fun autoOpenOnlyColdStartPasswordOff() {
        // NFT-TOUR D7: password switch OFF + first unlock
        // screen of the process opens directly.
        assertTrue(
            WatchSessionPolicy.autoOpenNoPassword(
                Gate.LOCKED, passwordRequired = false, alreadyAttempted = false,
            ),
        )
        // A password-required vault never auto-opens.
        assertFalse(
            WatchSessionPolicy.autoOpenNoPassword(
                Gate.LOCKED, passwordRequired = true, alreadyAttempted = false,
            ),
        )
        // Manual/auto lock later in the process stays locked.
        assertFalse(
            WatchSessionPolicy.autoOpenNoPassword(
                Gate.LOCKED, passwordRequired = false, alreadyAttempted = true,
            ),
        )
        // No other gate auto-opens (watch already opens direct).
        for (gate in listOf(Gate.WATCH, Gate.UNLOCKED, Gate.NEEDS_WALLET)) {
            assertFalse(
                WatchSessionPolicy.autoOpenNoPassword(
                    gate, passwordRequired = false, alreadyAttempted = false,
                ),
            )
        }
    }

    @Test
    fun signingRequiresUnlockedAndNotWatching() {
        assertTrue(WatchSessionPolicy.signingAllowed(Gate.UNLOCKED, watching = false))
        assertFalse(WatchSessionPolicy.signingAllowed(Gate.UNLOCKED, watching = true))
        assertFalse(WatchSessionPolicy.signingAllowed(Gate.WATCH, watching = true))
        assertFalse(WatchSessionPolicy.signingAllowed(Gate.WATCH, watching = false))
        assertFalse(WatchSessionPolicy.signingAllowed(Gate.LOCKED, watching = false))
        assertFalse(WatchSessionPolicy.signingAllowed(Gate.NEEDS_WALLET, watching = false))
    }
}
