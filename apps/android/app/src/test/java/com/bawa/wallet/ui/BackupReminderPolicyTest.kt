package com.bawa.wallet.ui

import android.content.SharedPreferences
import com.bawa.wallet.vault.WalletBackupState
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Q1 (Bawa, 7 Dec 2026): the postponed-backup reminder's
 * ladder, pinned — NONE without an outstanding backup, GENTLE
 * while the postponement is fresh and undismissed, FIRM at
 * the dismissal limit or 72 hours, URGENT at 7 days or at
 * the significant-funds rung. Only the gentle rung may be
 * dismissed, and only per appearance.
 */
class BackupReminderPolicyTest {

    /** In-memory SharedPreferences with real Long/Int/Boolean
     *  storage — the surface the policy's bookkeeping uses. */
    private class FakePrefs : SharedPreferences {
        val longs = mutableMapOf<String, Long>()
        val ints = mutableMapOf<String, Int>()

        override fun getLong(key: String, defValue: Long): Long = longs[key] ?: defValue
        override fun getInt(key: String, defValue: Int): Int = ints[key] ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
        override fun getString(key: String, defValue: String?): String? = defValue
        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getFloat(key: String, defValue: Float): Float = defValue
        override fun getAll(): MutableMap<String, *> =
            throw UnsupportedOperationException("not used by the policy")
        override fun contains(key: String): Boolean = key in longs || key in ints
        override fun edit(): SharedPreferences.Editor = Editor()

        inner class Editor : SharedPreferences.Editor {
            private val putLongs = mutableMapOf<String, Long>()
            private val putInts = mutableMapOf<String, Int>()
            override fun putLong(key: String, value: Long): SharedPreferences.Editor {
                putLongs[key] = value
                return this
            }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor {
                putInts[key] = value
                return this
            }

            override fun apply() {
                longs.putAll(putLongs)
                ints.putAll(putInts)
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun clear(): SharedPreferences.Editor = this
            override fun remove(key: String): SharedPreferences.Editor = this
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = this
            override fun putString(key: String, value: String?): SharedPreferences.Editor = this
            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = this
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = this
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    private val now = 100L * 24 * 60 * 60 * 1000 // an arbitrary fixed "now"

    private fun level(
        state: WalletBackupState? = WalletBackupState.DEFERRED,
        deferredAtMs: Long = now,
        dismissals: Int = 0,
        totalUsd: BigDecimal? = null,
    ) = BackupReminderPolicy.level(state, deferredAtMs, dismissals, now, totalUsd)

    @Test
    fun noOutstandingBackupNoReminder() {
        assertEquals(BackupReminderPolicy.Level.NONE, level(state = WalletBackupState.VERIFIED))
        assertEquals(BackupReminderPolicy.Level.NONE, level(state = null))
        // Even an ancient, much-dismissed, well-funded state
        // shows nothing once the record is not DEFERRED.
        assertEquals(
            BackupReminderPolicy.Level.NONE,
            level(
                state = WalletBackupState.VERIFIED,
                deferredAtMs = now - BackupReminderPolicy.URGENT_AFTER_MS * 2,
                dismissals = 99,
                totalUsd = BigDecimal("100000"),
            ),
        )
    }

    @Test
    fun freshPostponementIsGentleAndDismissible() {
        val gentle = level()
        assertEquals(BackupReminderPolicy.Level.GENTLE, gentle)
        assertTrue(BackupReminderPolicy.dismissible(gentle))
        // An unknown deferral instant (bookkeeping lost) is
        // still a fresh postponement, never a hidden one.
        assertEquals(BackupReminderPolicy.Level.GENTLE, level(deferredAtMs = 0L))
    }

    @Test
    fun dismissalLimitMakesItFirm() {
        assertEquals(
            BackupReminderPolicy.Level.GENTLE,
            level(dismissals = BackupReminderPolicy.DISMISS_LIMIT - 1),
        )
        val firm = level(dismissals = BackupReminderPolicy.DISMISS_LIMIT)
        assertEquals(BackupReminderPolicy.Level.FIRM, firm)
        assertTrue(BackupReminderPolicy.dismissible(firm)) // Later snoozes (15 Dec)
    }

    @Test
    fun ageMakesItFirmAtSeventyTwoHours() {
        assertEquals(
            BackupReminderPolicy.Level.GENTLE,
            level(deferredAtMs = now - BackupReminderPolicy.FIRM_AFTER_MS + 1),
        )
        assertEquals(
            BackupReminderPolicy.Level.FIRM,
            level(deferredAtMs = now - BackupReminderPolicy.FIRM_AFTER_MS),
        )
    }

    @Test
    fun ageMakesItUrgentAtSevenDays() {
        assertEquals(
            BackupReminderPolicy.Level.FIRM,
            level(deferredAtMs = now - BackupReminderPolicy.URGENT_AFTER_MS + 1),
        )
        val urgent = level(deferredAtMs = now - BackupReminderPolicy.URGENT_AFTER_MS)
        assertEquals(BackupReminderPolicy.Level.URGENT, urgent)
        assertTrue(BackupReminderPolicy.dismissible(urgent)) // Later snoozes (15 Dec)
    }

    @Test
    fun significantFundsMakeItUrgent() {
        // The rung is inclusive: at the figure, the funds are
        // significant. Below it, a fresh postponement is gentle.
        assertEquals(
            BackupReminderPolicy.Level.URGENT,
            level(totalUsd = BackupReminderPolicy.URGENT_VALUE_USD),
        )
        assertEquals(
            BackupReminderPolicy.Level.GENTLE,
            level(totalUsd = BigDecimal("499.99")),
        )
        // An unpriced portfolio never invents the rung.
        assertEquals(BackupReminderPolicy.Level.GENTLE, level(totalUsd = null))
    }

    @Test
    fun linesFollowTheLevel() {
        assertEquals(
            BackupReminderPolicy.URGENT_LINE,
            BackupReminderPolicy.line(BackupReminderPolicy.Level.URGENT),
        )
        assertEquals(
            BackupReminderPolicy.LINE,
            BackupReminderPolicy.line(BackupReminderPolicy.Level.GENTLE),
        )
        assertEquals(
            BackupReminderPolicy.LINE,
            BackupReminderPolicy.line(BackupReminderPolicy.Level.FIRM),
        )
        // The urgent line names what is at stake; neither line
        // may read as reassurance.
        assertTrue(BackupReminderPolicy.URGENT_LINE.contains("holds funds"))
        assertFalse(BackupReminderPolicy.LINE.contains("safe"))
    }

    @Test
    fun bookkeepingRoundTripsThroughPrefs() {
        val prefs = FakePrefs()
        assertEquals(0L, BackupReminderPolicy.deferredAtMs(prefs))
        assertEquals(0, BackupReminderPolicy.dismissalCount(prefs))

        BackupReminderPolicy.recordDeferral(prefs, now)
        assertEquals(now, BackupReminderPolicy.deferredAtMs(prefs))

        BackupReminderPolicy.recordDismissal(prefs)
        BackupReminderPolicy.recordDismissal(prefs)
        assertEquals(2, BackupReminderPolicy.dismissalCount(prefs))

        // A fresh postponement restarts the ladder.
        BackupReminderPolicy.recordDeferral(prefs, now + 1)
        assertEquals(now + 1, BackupReminderPolicy.deferredAtMs(prefs))
        assertEquals(0, BackupReminderPolicy.dismissalCount(prefs))
    }

    @Test
    fun laterSnoozesForADayAtEveryRung() {
        // Bawa phone verdict 15 Dec 2026: pop-up looped.
        val snoozedUntil = BackupReminderPolicy.snoozeUntil(now)
        assertEquals(now + BackupReminderPolicy.SNOOZE_MS, snoozedUntil)
        for (dismissals in listOf(0, BackupReminderPolicy.DISMISS_LIMIT, 99)) {
            assertEquals(
                BackupReminderPolicy.Level.NONE,
                BackupReminderPolicy.level(
                    WalletBackupState.DEFERRED, now, dismissals,
                    now + 60_000L, null, snoozedUntilMs = snoozedUntil,
                ),
            )
        }
        // After the snooze it may return once — not loop.
        assertTrue(
            BackupReminderPolicy.level(
                WalletBackupState.DEFERRED, now, 0,
                snoozedUntil + 1, null, snoozedUntilMs = snoozedUntil,
            ) != BackupReminderPolicy.Level.NONE,
        )
    }

    @Test
    fun completedBackupNeverRepromptsEvenUnsnoozed() {
        assertEquals(
            BackupReminderPolicy.Level.NONE,
            BackupReminderPolicy.level(
                WalletBackupState.VERIFIED, now, 99,
                now + BackupReminderPolicy.URGENT_AFTER_MS * 4,
                java.math.BigDecimal("100000"), snoozedUntilMs = 0L,
            ),
        )
        val prefs = FakePrefs()
        BackupReminderPolicy.recordDismissal(prefs, now)
        assertEquals(
            now + BackupReminderPolicy.SNOOZE_MS,
            BackupReminderPolicy.snoozedUntilMs(prefs),
        )
    }
}
