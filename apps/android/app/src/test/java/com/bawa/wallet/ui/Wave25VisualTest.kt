package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave25 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * remaining bare Text (picker/chain menu, dialog
 * safety, phrase warning, errors, settle verbs) +
 * inherited identity/money/trust/completeness ink.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave25CaptureTest PNGs wave25-*.
 */
class Wave25VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun menuBareTextOptIn() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("strongMenuOption: Boolean = false"))
        assertTrue(h.contains("menu option identity"))
        for (f in listOf("AddToken.kt", "Contacts.kt",
            "BatchSend.kt", "Receive.kt", "Settings.kt")) {
            assertTrue(f, screen(f).contains("strongMenuOption = true"))
        }
        assertTrue(screen("Onboarding.kt")
            .contains("chain menu identity"))
        assertFalse(screen("Activity.kt").contains("strongMenuOption"))
        assertFalse(screen("Portfolio.kt").contains("Wave25"))
        assertFalse(screen("Defense.kt").contains("Wave25"))
    }
    @Test fun dialogAndPhraseSafetyInk() {
        assertTrue(read("ui/AppRoot.kt")
            .contains("dialog safety body"))
        assertTrue(read("ui/ScreenshotDetection.kt")
            .contains("dialog safety body"))
        assertTrue(screen("Unlock.kt")
            .contains("dialog safety body"))
        assertTrue(screen("Settings.kt")
            .contains("phrase safety bodyMedium full ink"))
        assertTrue(screen("More.kt").contains("Wave25: explicit full ink"))
        assertTrue(screen("InAppBrowser.kt")
            .contains("Wave25: explicit full ink"))
        assertTrue(screen("StepUpChallenge.kt")
            .contains("Wave25: explicit full ink"))
    }
    @Test fun bareErrorsBodyMedium() {
        assertTrue(screen("Onboarding.kt")
            .contains("bare error bodyMedium"))
        assertTrue(screen("ReplacementReview.kt")
            .contains("bare error bodyMedium"))
        assertTrue(screen("Send.kt")
            .contains("bare error bodyMedium"))
        assertTrue(screen("Settings.kt")
            .contains("bare error bodyMedium"))
        assertTrue(screen("BatchSend.kt")
            .contains("completeness verdict"))
        assertTrue(read("ui/FieldComposition.kt")
            .contains("field error explicit"))
    }
    @Test fun settleVerbsAndIdentityInk() {
        assertTrue(screen("AddressBlock.kt")
            .contains("settle verb titleMedium"))
        assertTrue(screen("Receive.kt")
            .contains("settle verb titleMedium"))
        assertFalse(screen("Receive.kt").contains(
            "onSurface, /* Wave25 explicit full ink */ " +
                "style = MaterialTheme.typography.titleMedium) " +
                "// Wave25: settle"))
        for (f in listOf("AddToken.kt", "Approvals.kt",
            "GlobalSearch.kt", "Licences.kt",
            "NftMarketplace.kt", "ScamGate.kt", "Scan.kt",
            "Positions.kt", "ResultScreen.kt",
            "ReplacementReview.kt")) {
            assertTrue(f, screen(f)
                .contains("Wave25: explicit full ink") ||
                screen(f).contains("Wave25 explicit full ink"))
        }
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt")) {
            assertFalse(f, screen(f).contains("Wave25"))
        }
    }
}
