package com.bawa.wallet.ui

import android.content.SharedPreferences
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PR-8 (pipeline plan 7.11): the step-up tier decision,
 * pinned — the threshold matrix (strictly above; equal
 * does not step up), disabled as a total no-op, the
 * unpriceable rule (an enabled step-up is never silently
 * skipped for a signing the app cannot price), the
 * not-applicable class, the one-shot grant's freshness
 * window, the challenge-completion legs, and the prefs
 * round-trip with its corrupt-value fallback.
 */
class StepUpPolicyTest {

    /** Minimal in-memory SharedPreferences: only the
     *  Boolean + String surface the policy uses is real. */
    private class FakePrefs : SharedPreferences {
        val booleans = mutableMapOf<String, Boolean>()
        val strings = mutableMapOf<String, String>()

        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            booleans[key] ?: defValue

        override fun getString(key: String, defValue: String?): String? =
            strings[key] ?: defValue

        override fun edit(): SharedPreferences.Editor = Editor()

        inner class Editor : SharedPreferences.Editor {
            private val putBooleans = mutableMapOf<String, Boolean>()
            private val putStrings = mutableMapOf<String, String>()
            override fun putBoolean(
                key: String,
                value: Boolean,
            ): SharedPreferences.Editor {
                putBooleans[key] = value
                return this
            }

            override fun putString(
                key: String,
                value: String?,
            ): SharedPreferences.Editor {
                if (value != null) putStrings[key] = value
                return this
            }

            override fun apply() {
                booleans.putAll(putBooleans)
                strings.putAll(putStrings)
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun clear(): SharedPreferences.Editor = this
            override fun remove(key: String): SharedPreferences.Editor = this
            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = this

            override fun putInt(key: String, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = this
        }

        override fun getAll(): MutableMap<String, *> =
            throw UnsupportedOperationException("not used by the policy")
        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getInt(key: String, defValue: Int): Int = defValue
        override fun getLong(key: String, defValue: Long): Long = defValue
        override fun getFloat(key: String, defValue: Float): Float = defValue
        override fun contains(key: String): Boolean =
            key in booleans || key in strings

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    private val enabled = StepUpSettings(enabled = true)
    private val disabled = StepUpSettings(enabled = false)

    @Test
    fun disabledNeverRequires() {
        assertFalse(
            StepUpPolicy.required(
                disabled,
                StepUpValue.Priced(BigDecimal("999999")),
            ),
        )
        assertFalse(StepUpPolicy.required(disabled, StepUpValue.Unpriceable))
        assertFalse(StepUpPolicy.required(disabled, StepUpValue.NotApplicable))
    }

    @Test
    fun pricedAboveThresholdRequires() {
        assertTrue(
            StepUpPolicy.required(
                enabled,
                StepUpValue.Priced(BigDecimal("1000.01")),
            ),
        )
    }

    @Test
    fun pricedExactlyAtThresholdDoesNotRequire() {
        // "Above" is strict — pinned so the boundary can
        // never drift silently.
        assertFalse(
            StepUpPolicy.required(
                enabled,
                StepUpValue.Priced(BigDecimal("1000")),
            ),
        )
    }

    @Test
    fun pricedBelowThresholdDoesNotRequire() {
        assertFalse(
            StepUpPolicy.required(
                enabled,
                StepUpValue.Priced(BigDecimal("999.99")),
            ),
        )
        assertFalse(
            StepUpPolicy.required(
                enabled,
                StepUpValue.Priced(BigDecimal.ZERO),
            ),
        )
    }

    @Test
    fun unpriceableRequiresWhenEnabled() {
        // The pinned rule: a price feed with no answer must
        // not silently skip a step-up the user enabled.
        assertTrue(StepUpPolicy.required(enabled, StepUpValue.Unpriceable))
    }

    @Test
    fun notApplicableNeverRequires() {
        assertFalse(StepUpPolicy.required(enabled, StepUpValue.NotApplicable))
    }

    @Test
    fun customThresholdIsRespected() {
        val settings = StepUpSettings(enabled = true, thresholdUsd = BigDecimal("100"))
        assertTrue(
            StepUpPolicy.required(settings, StepUpValue.Priced(BigDecimal("150"))),
        )
        assertFalse(
            StepUpPolicy.required(settings, StepUpValue.Priced(BigDecimal("50"))),
        )
    }

    @Test
    fun grantFreshnessWindow() {
        val now = 1_000_000L
        assertFalse(StepUpPolicy.grantFresh(null, now))
        assertTrue(StepUpPolicy.grantFresh(now, now))
        assertTrue(
            StepUpPolicy.grantFresh(now - StepUpPolicy.FRESH_WINDOW_MS, now),
        )
        assertFalse(
            StepUpPolicy.grantFresh(now - StepUpPolicy.FRESH_WINDOW_MS - 1, now),
        )
        // A grant stamped in the future (clock skew) is not fresh.
        assertFalse(StepUpPolicy.grantFresh(now + 1, now))
    }

    @Test
    fun grantIsBoundToActionAndValue() {
        val now = 1_000_000L
        val grant = StepUpPolicy.Grant(
            action = "send",
            value = StepUpValue.Priced(BigDecimal("1500")),
            grantedAtMs = now,
        )
        assertTrue(
            StepUpPolicy.grantCovers(
                grant, "send", StepUpValue.Priced(BigDecimal("1500")), now,
            ),
        )
        // 2% price drift on re-confirm still covers.
        assertTrue(
            StepUpPolicy.grantCovers(
                grant, "send", StepUpValue.Priced(BigDecimal("1520")), now,
            ),
        )
        // A materially larger signing does not ride the grant.
        assertFalse(
            StepUpPolicy.grantCovers(
                grant, "send", StepUpValue.Priced(BigDecimal("5000")), now,
            ),
        )
        // A different action never rides it.
        assertFalse(
            StepUpPolicy.grantCovers(
                grant, "swap", StepUpValue.Priced(BigDecimal("10")), now,
            ),
        )
        assertFalse(
            StepUpPolicy.grantCovers(grant, "send", StepUpValue.Unpriceable, now),
        )
        val unpriceable = grant.copy(value = StepUpValue.Unpriceable)
        assertTrue(
            StepUpPolicy.grantCovers(
                unpriceable, "send", StepUpValue.Unpriceable, now,
            ),
        )
        assertFalse(
            StepUpPolicy.grantCovers(
                grant, "send", StepUpValue.Priced(BigDecimal("1")),
                now + StepUpPolicy.FRESH_WINDOW_MS + 1,
            ),
        )
    }

    @Test
    fun challengeCompletionMatrix() {
        val passwordOnly = StepUpChallengeState(action = "send", biometricRequired = false)
        assertFalse(StepUpPolicy.challengeComplete(passwordOnly))
        assertTrue(
            StepUpPolicy.challengeComplete(passwordOnly.copy(passwordDone = true)),
        )

        val bothLegs = StepUpChallengeState(action = "send", biometricRequired = true)
        assertFalse(
            StepUpPolicy.challengeComplete(bothLegs.copy(passwordDone = true)),
        )
        assertFalse(
            StepUpPolicy.challengeComplete(bothLegs.copy(biometricDone = true)),
        )
        assertTrue(
            StepUpPolicy.challengeComplete(
                bothLegs.copy(passwordDone = true, biometricDone = true),
            ),
        )
    }

    @Test
    fun settingsRoundTripThroughPrefs() {
        val prefs = FakePrefs()
        // Absent keys: the defaults — ON since Q2 (Bawa,
        // 7 Dec 2026; PR-8 shipped OFF as the plan's
        // assumption), $1,000.
        val defaults = StepUpPolicy.load(prefs)
        assertTrue(defaults.enabled)
        assertEquals(0, defaults.thresholdUsd.compareTo(BigDecimal("1000")))

        StepUpPolicy.save(
            prefs,
            StepUpSettings(enabled = true, thresholdUsd = BigDecimal("500")),
        )
        val loaded = StepUpPolicy.load(prefs)
        assertTrue(loaded.enabled)
        assertEquals(0, loaded.thresholdUsd.compareTo(BigDecimal("500")))

        // A corrupt stored threshold falls back to the
        // default rather than crashing or inventing a figure.
        prefs.strings[StepUpPolicy.KEY_THRESHOLD_USD] = "not-a-number"
        assertEquals(
            0,
            StepUpPolicy.load(prefs).thresholdUsd
                .compareTo(StepUpPolicy.DEFAULT_THRESHOLD_USD),
        )
    }

    @Test
    fun corruptStoredFiguresFailTowardMoreChecking() {
        // F-03: a corrupt threshold/cap pref must not load
        // as an effectively infinite figure (step-up silently
        // disabled) nor expand on save. Only offered options
        // load; anything else is the default.
        val prefs = FakePrefs()
        prefs.strings[StepUpPolicy.KEY_THRESHOLD_USD] = "1e1000000"
        prefs.strings[StepUpPolicy.KEY_DAILY_CAP_USD] = "999999999"
        val loaded = StepUpPolicy.load(prefs)
        assertEquals(
            0,
            loaded.thresholdUsd
                .compareTo(StepUpPolicy.DEFAULT_THRESHOLD_USD),
        )
        assertEquals(
            0,
            loaded.dailyCapUsd
                .compareTo(StepUpPolicy.DEFAULT_DAILY_CAP_USD),
        )
        // Save writes only offered figures, short strings.
        StepUpPolicy.save(
            prefs,
            StepUpSettings(
                thresholdUsd = BigDecimal("1E+1000000"),
                dailyCapUsd = BigDecimal("-5"),
            ),
        )
        assertEquals(
            "1000", prefs.strings[StepUpPolicy.KEY_THRESHOLD_USD],
        )
        assertEquals(
            "2000", prefs.strings[StepUpPolicy.KEY_DAILY_CAP_USD],
        )
        // A corrupt spent total saturates instead of
        // resetting the cap's counting to zero, and
        // recordSpend never writes an expanded string.
        prefs.strings[StepUpPolicy.KEY_DAILY_SPENT_DATE] = "2026-12-17"
        prefs.strings[StepUpPolicy.KEY_DAILY_SPENT_USD] = "1e1000000"
        assertTrue(
            StepUpPolicy.spentToday(prefs, "2026-12-17") >
                StepUpPolicy.DAILY_CAP_OPTIONS_USD.max(),
        )
        StepUpPolicy.recordSpend(
            prefs, "2026-12-17", BigDecimal("1E-1000000"),
        )
        assertTrue(
            prefs.strings[StepUpPolicy.KEY_DAILY_SPENT_USD]!!.length < 30,
        )
    }

    @Test
    fun storedOffSurvivesTheQ2DefaultFlip() {
        // Q2's boundary, pinned: the flipped default governs
        // ONLY the no-stored-preference case. A user who
        // explicitly turned the step-up off before the flip
        // keeps it off — their stored value is a decision,
        // not an absence.
        val prefs = FakePrefs()
        StepUpPolicy.save(prefs, StepUpSettings(enabled = false))
        assertFalse(StepUpPolicy.load(prefs).enabled)
        // And a stored ON (an explicit opt-in under the old
        // default) still loads ON.
        StepUpPolicy.save(prefs, StepUpSettings(enabled = true))
        assertTrue(StepUpPolicy.load(prefs).enabled)
    }
}
