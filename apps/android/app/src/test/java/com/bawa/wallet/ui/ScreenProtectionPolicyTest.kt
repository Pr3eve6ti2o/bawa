package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S6-1: the screenshot-blocking decision, pinned — every
 * surface in the closed set is FLAG_SECURE-flagged, so the
 * single window MainActivity creates is flagged as a whole.
 * If a future surface ever opts out, these tests are the
 * deliberate speed bump that forces the decision into the
 * open.
 */
class ScreenProtectionPolicyTest {

    @Test
    fun everySurfaceIsSecureFlagged() {
        for (surface in AppSurface.entries) {
            assertTrue(
                "$surface must be secure-flagged",
                ScreenProtectionPolicy.flagSecure(surface),
            )
        }
    }

    @Test
    fun theWindowDecisionIsSecure() {
        assertTrue(ScreenProtectionPolicy.windowFlagSecure())
    }

    @Test
    fun theSurfaceSetIsTheClosedFour() {
        // Onboarding (phrase), unlock, the wallet, overlays —
        // a fifth surface is a design decision, not an accident.
        assertEquals(
            listOf("ONBOARDING", "UNLOCK", "WALLET", "OVERLAY"),
            AppSurface.entries.map { it.name },
        )
    }

    @Test
    fun theSettingsStatementNamesTheConsequence() {
        // The user-facing cost (no screenshots anywhere,
        // including Receive) is part of the shipped statement,
        // not a surprise discovered at the gallery.
        assertTrue(ScreenProtectionPolicy.SETTINGS_LINE.contains("blocked on every screen"))
        assertTrue(ScreenProtectionPolicy.SETTINGS_LINE.contains("can't be turned off"))
        assertTrue(ScreenProtectionPolicy.SETTINGS_LINE.contains("Receive"))
    }
}
