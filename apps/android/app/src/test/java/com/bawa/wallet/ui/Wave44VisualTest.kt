package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave44 visual (mega, floor 06:27 IST 20 Dec 2026):
 * Text-no-maxLines safety/identity/money census
 * continuing Wave43 StepUpChallenge.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes/dapp files untouched.
 * Visual proof: Wave44CaptureTest wave44-*.
 */
class Wave44VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun allowlistSafetyUncapped() {
        val a = screen("AllowlistGate.kt")
        for (s in listOf("allowlist first-payment safety uncapped",
            "allowlist verdict safety uncapped",
            "allowlist entered-name safety uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun addressIdentityUncapped() {
        val a = screen("AddressBlock.kt")
        for (s in listOf("address identity uncapped",
            "sheet address identity uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun poisoningSafetyUncapped() {
        val a = screen("PoisoningTakeover.kt")
        for (s in listOf("poisoning address identity uncapped",
            "poisoning headline safety uncapped",
            "poisoning body safety uncapped",
            "poisoning full-different safety uncapped",
            "poisoning compare safety uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun batchMoneyVerdictUncapped() {
        val a = screen("BatchSend.kt")
        for (s in listOf("batch completeness verdict uncapped",
            "batch recipients header uncapped",
            "batch separate detail uncapped",
            "batch recipient identity uncapped",
            "batch fee money uncapped",
            "batch finished verdict uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun replacementSafetyAndAutoroutesUntouched() {
        val a = screen("ReplacementReview.kt")
        for (s in listOf("replacement speed heading safety uncapped",
            "replacement new-fee label money uncapped",
            "replacement cancel body safety uncapped",
            "replacement winner-hash identity uncapped",
            "replacement error safety uncapped")) {
            assertTrue(s, a.contains(s))
        }
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt", "InAppBrowser.kt",
            "Discover.kt")) {
            assertFalse(f, screen(f).contains("Wave44"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave44"))
    }
}
