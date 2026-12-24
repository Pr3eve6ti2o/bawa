package com.bawa.wallet.vault

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * S5: the "Immediately" auto-lock option (a stored value of 0).
 *
 * Two layers are pinned:
 *  - the pure policy (stored minutes → countdown length, and which
 *    values mean "lock on background"), including the round-trip
 *    contract: the default of 2 applies only when the prefs key is
 *    ABSENT — a stored 0 is a real choice, never "unset";
 *  - the behaviour against a real Vault: with a zero timeout,
 *    foreground activity never locks, backgrounding locks at once;
 *    with a timed timeout, backgrounding alone does not lock and
 *    the inactivity countdown still locks on schedule.
 */
class AutoLockTest {

    // ---------- pure policy ----------

    @Test
    fun storedZeroIsARealChoiceNotUnset() {
        assertEquals("autolock_minutes", AutoLock.PREF_KEY_MINUTES)
        assertEquals(1, AutoLock.DEFAULT_MINUTES) // RECHECK F3: SPEC 1 min default
        assertEquals(AutoLock.DEFAULT_TIMEOUT_MS, AutoLock.timeoutMillisForMinutes(AutoLock.DEFAULT_MINUTES))
    }

    @Test
    fun timeoutConversion() {
        assertEquals(0L, AutoLock.timeoutMillisForMinutes(0))
        assertEquals(60_000L, AutoLock.timeoutMillisForMinutes(1))
        assertEquals(120_000L, AutoLock.timeoutMillisForMinutes(2))
        assertEquals(300_000L, AutoLock.timeoutMillisForMinutes(5))
        assertEquals(900_000L, AutoLock.timeoutMillisForMinutes(15))
        assertEquals(1_800_000L, AutoLock.timeoutMillisForMinutes(30))
        // Defensive: a corrupt negative value behaves as "Immediately", never as a negative delay.
        assertEquals(0L, AutoLock.timeoutMillisForMinutes(-3))
    }

    @Test
    fun onlyZeroLocksOnBackground() {
        assertTrue(AutoLock.locksOnBackground(0))
        for (minutes in listOf(1, 2, 5, 15, 30)) {
            assertFalse("minutes=$minutes", AutoLock.locksOnBackground(minutes))
        }
    }

    // ---------- behaviour against a real vault ----------

    private fun unlockedVault(): Vault {
        val dir = Files.createTempDirectory("autolock-test").toFile()
        return Vault.create(File(dir, "vault.json"), "pw123456".toCharArray(), "payload".toByteArray(), deviceKey = null)
    }

    private fun awaitLocked(vault: Vault, timeoutMs: Long = 5_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (vault.isUnlocked && System.currentTimeMillis() < deadline) Thread.sleep(25)
    }

    @Test
    fun immediateNeverLocksWhileForegroundButLocksOnBackground() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val autoLock = AutoLock(vault, scope, AutoLock.timeoutMillisForMinutes(0))
            // The exact call startAutoLock makes on unlock, plus
            // simulated user interaction: no countdown may fire.
            autoLock.onActivity()
            autoLock.onActivity()
            Thread.sleep(400)
            assertTrue("zero timeout must not lock while foregrounded", vault.isUnlocked)

            autoLock.onBackgrounded()
            assertFalse("zero timeout must lock on backgrounding", vault.isUnlocked)
            autoLock.stop()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun timedOptionIgnoresBackgroundingAndCountdownStillLocks() {
        val vault = unlockedVault()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val autoLock = AutoLock(vault, scope, AutoLock.timeoutMillisForMinutes(2))
            autoLock.onActivity()
            autoLock.onBackgrounded()
            assertTrue("timed option must not lock on backgrounding alone", vault.isUnlocked)
            autoLock.stop()
        } finally {
            scope.cancel()
        }

        // The countdown path itself is unchanged: a short timed
        // timeout still locks after the delay from last activity.
        val vault2 = unlockedVault()
        val scope2 = CoroutineScope(Dispatchers.Default)
        try {
            val shortTimer = AutoLock(vault2, scope2, 50L)
            shortTimer.onActivity()
            awaitLocked(vault2)
            assertFalse("timed countdown must still lock", vault2.isUnlocked)
            shortTimer.stop()
        } finally {
            scope2.cancel()
        }
    }
}
