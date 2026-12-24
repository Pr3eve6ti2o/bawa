package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VU4: the appearance persistence mapping — stored strings
 * round-trip, absent/garbage values fall back to System (never
 * a guessed theme), and the resolution truth table (the user's
 * choice wins over the system setting; System defers).
 */
class AppearanceTest {

    @Test
    fun storedValuesRoundTrip() {
        for (mode in AppearanceMode.entries) {
            assertEquals(mode, Appearance.fromStored(Appearance.storedValue(mode)))
        }
    }

    @Test
    fun absentOrGarbageStoredValueIsSystem() {
        assertEquals(AppearanceMode.SYSTEM, Appearance.fromStored(null))
        assertEquals(AppearanceMode.SYSTEM, Appearance.fromStored(""))
        assertEquals(AppearanceMode.SYSTEM, Appearance.fromStored("sepia"))
        assertEquals(AppearanceMode.SYSTEM, Appearance.fromStored("DARK"))
    }

    @Test
    fun resolveDarkTruthTable() {
        // System defers to the phone.
        assertTrue(Appearance.resolveDark(AppearanceMode.SYSTEM, systemDark = true))
        assertFalse(Appearance.resolveDark(AppearanceMode.SYSTEM, systemDark = false))
        // Explicit choices win over the phone, both ways.
        assertTrue(Appearance.resolveDark(AppearanceMode.DARK, systemDark = false))
        assertFalse(Appearance.resolveDark(AppearanceMode.LIGHT, systemDark = true))
        assertTrue(Appearance.resolveDark(AppearanceMode.DARK, systemDark = true))
        assertFalse(Appearance.resolveDark(AppearanceMode.LIGHT, systemDark = false))
        assertTrue(Appearance.resolveDark(AppearanceMode.NIGHT, systemDark = false))
        assertTrue(Appearance.resolveNight(AppearanceMode.NIGHT))
        assertFalse(Appearance.resolveNight(AppearanceMode.DARK))
    }

    @Test
    fun labelsAreThePickerOptions() {
        assertEquals(
            listOf("System", "Light", "Dark", "Night"),
            AppearanceMode.entries.map { Appearance.label(it) },
        )
    }
}
