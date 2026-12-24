package com.bawa.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DEEP-FIX (DL-077 / DL-126): the shared settings-store name
 * lives in exactly one constant, and the constant's value is
 * the name every existing install already has on disk —
 * changing it would orphan every user's settings.
 */
class SettingsPrefsTest {

    @Test
    fun theSharedStoreNameIsTheOnDiskName() {
        assertEquals("wallet-settings", SettingsPrefs.NAME)
    }
}
