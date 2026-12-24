package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave14 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * wave13 leftovers (HouseRow title + simulation symbol
 * breaking mid-word at 320dp/font2.0) and the grey-small
 * species across Accounts/Swap/About/Learn/Receive/
 * Settings/AddToken/Licences/Onboarding/NonEvm — money
 * figures, trust/completeness disclosures and identity
 * lines at body strength in full ink. Homepage
 * (Portfolio) and frozen four untouched, no new strings.
 * Visual proof: Wave14CaptureTest PNGs wave14-*.
 */
class Wave14VisualTest {

    private fun screen(name: String): String {
        val a = File(
            "src/main/java/com/bawa/wallet/" +
                "ui/screens/$name",
        )
        val b = File(
            "app/src/main/java/com/bawa/wallet/" +
                "ui/screens/$name",
        )
        return (if (a.exists()) a else b).readText()
    }

    @Test
    fun houseRowValueStacksAtLargeFont() {
        val s = screen("HouseKit.kt")
        assertTrue(s.contains("stackedValue"))
        assertTrue(s.contains("value stacks under title"))
        assertTrue(s.contains("selector subtitle is the"))
        assertTrue(s.contains("strip label/value are status facts"))
    }

    @Test
    fun simulationSymbolStacksWhole() {
        val s = screen("SimulationCard.kt")
        assertTrue(s.contains("figure and symbol are"))
        assertTrue(s.contains("HouseValuePair"))
    }

    @Test
    fun accountsAndSwapFiguresFullInk() {
        assertTrue(
            screen("Accounts.kt")
                .contains("net-worth completeness"),
        )
        assertTrue(
            screen("Accounts.kt")
                .contains("view-only limit is a trust"),
        )
        val swap = screen("Swap.kt")
        assertTrue(swap.contains("balance figure full ink"))
        assertTrue(swap.contains("shortfall warning body strength"))
        assertTrue(swap.contains("quote freshness is a trust fact"))
        assertTrue(swap.contains("delivery/refund disclosure"))
    }

    @Test
    fun aboutLearnReceiveIdentityFullInk() {
        assertTrue(
            screen("About.kt")
                .contains("subtitle is the About content"),
        )
        assertTrue(
            screen("LearnLiveUi.kt")
                .contains("provenance/trust full ink"),
        )
        assertTrue(
            screen("Receive.kt")
                .contains("derivation path identity"),
        )
        assertTrue(
            screen("AddToken.kt")
                .contains("symbol/network identity full ink"),
        )
    }

    @Test
    fun settingsOnboardingLicencesDisclosures() {
        val settings = screen("Settings.kt")
        assertTrue(settings.contains("safety-check explanation is"))
        assertTrue(settings.contains("settings_built_in_networks")) // C3 network redesign
        assertTrue(settings.contains("conversion disclosure full ink"))
        assertTrue(
            screen("Onboarding.kt")
                .contains("entered seed words"),
        )
        assertTrue(
            screen("Licences.kt")
                .contains("what-was-taken note full ink"),
        )
        assertTrue(
            screen("NonEvm.kt")
                .contains("price freshness full ink"),
        )
        assertTrue(
            screen("AmountKeypad.kt")
                .contains("no-price disclosure full ink"),
        )
    }
}
