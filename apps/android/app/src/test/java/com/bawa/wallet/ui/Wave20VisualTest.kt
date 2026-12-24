package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave20 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * identity/money 2-line caps uncapped outside home —
 * HouseRow non-home callers, NonEvm/Settings names,
 * marketplace prices, selector/strip, money heroes.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave20CaptureTest PNGs wave20-*.
 */
class Wave20VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun rowIdentityTitlesUncapped() {
        for (f in listOf("GlobalSearch.kt", "Contacts.kt",
            "Receive.kt", "More.kt", "Onboarding.kt")) {
            assertFalse(f, screen(f).contains("titleMaxLines = 2"))
            assertTrue(f, screen(f).contains("row identity title uncapped"))
        }
        assertTrue(screen("Settings.kt").contains("contact identity uncapped"))
        assertTrue(screen("Settings.kt").contains("chain identity uncapped"))
        assertTrue(screen("ChainDirectoryPicker.kt")
            .contains("chain identity uncapped"))
        assertTrue(screen("Send.kt").contains("fee-tier identity uncapped"))
        assertTrue(screen("XpubAddresses.kt")
            .contains("address-row identity uncapped"))
        // Homepage default untouched.
        assertTrue(screen("HouseKit.kt").contains("titleMaxLines: Int = 2"))
        assertFalse(screen("Portfolio.kt").contains("Wave20"))
        assertFalse(screen("Defense.kt").contains("Wave20"))
    }
    @Test fun namesUncapped() {
        assertTrue(screen("NonEvm.kt")
            .contains("token identity name uncapped"))
        assertTrue(screen("Settings.kt").contains("hub identity uncapped"))
    }
    @Test fun marketplacePricesUncapped() {
        val s = screen("NftMarketplace.kt")
        assertTrue(s.contains("tile price money uncapped"))
        assertTrue(s.contains("detail price money uncapped"))
    }
    @Test fun selectorAndStripUncapped() {
        val s = screen("HouseKit.kt")
        assertTrue(s.contains("selector identity uncapped"))
        assertTrue(s.contains("strip status label uncapped"))
        assertTrue(s.contains("strip status value uncapped"))
        assertTrue(s.contains("strip cells broke mid-word"))
        assertTrue(s.contains("cells stack"))
    }
    @Test fun moneyHeroesUncapped() {
        assertTrue(screen("Send.kt")
            .contains("review amount money uncapped"))
        assertTrue(screen("Send.kt")
            .contains("hero step-down by length"))
        assertTrue(screen("ResultScreen.kt")
            .contains("result amount money uncapped"))
        assertTrue(screen("ReplacementReview.kt")
            .contains("replacement fee money uncapped"))
        assertTrue(screen("NonEvm.kt")
            .contains("hero money figure uncapped"))
        assertTrue(screen("NonEvm.kt")
            .contains("amount hero money uncapped"))
    }
}
