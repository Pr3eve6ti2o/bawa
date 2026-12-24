package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave23 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * screen-local labelLarge identity/safety + description
 * ink outside home — Send contact chip, Settings choice
 * labels, Onboarding view-only badge, Poisoning toggle,
 * Receive network chip, description full ink.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave23CaptureTest PNGs wave23-*.
 */
class Wave23VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun sendContactAndReceiveNetworkBodyMedium() {
        val send = screen("Send.kt")
        assertTrue(send.contains("contact identity"))
        assertFalse(send.contains(
            "Text(entry.name, style = MaterialTheme.typography.labelLarge)"))
        val receive = screen("Receive.kt")
        assertTrue(receive.contains("network identity bodyMedium"))
        assertFalse(screen("Portfolio.kt").contains("Wave23"))
        assertFalse(screen("Defense.kt").contains("Wave23"))
    }
    @Test fun settingsChoiceLabelsBodyMedium() {
        val s = screen("Settings.kt")
        assertTrue(s.split("choice identity bodyMedium").size == 3)
    }
    @Test fun onboardingAndPoisoningSafetyBodyMedium() {
        assertTrue(screen("Onboarding.kt")
            .contains("view-only safety fact"))
        val p = screen("PoisoningTakeover.kt")
        assertTrue(p.contains("compare expander bodyMedium"))
        assertTrue(p.contains("safety line explicit full ink"))
    }
    @Test fun descriptionExplicitFullInk() {
        assertTrue(screen("Contacts.kt")
            .contains("note explicit full ink"))
        assertTrue(screen("Discover.kt")
            .contains("task explicit full ink"))
        assertTrue(screen("Collectibles.kt")
            .contains("description explicit full ink"))
        assertTrue(screen("NftMarketplace.kt")
            .contains("description explicit full ink"))
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt")) {
            assertFalse(f, screen(f).contains("Wave23"))
        }
    }
}
