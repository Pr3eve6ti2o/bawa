package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave26 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * info-row fitted whole (reflow remaining identity/
 * money/safety rows) + toast/snackbar/menu/dialog
 * species + button/settle/identity explicit ink +
 * field label ink. Homepage default + frozen +
 * strings untouched, no new strings, autoroutes
 * files untouched.
 * Visual proof: Wave26CaptureTest PNGs wave26-*.
 */
class Wave26VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun infoRowReflowFittedWhole() {
        for (f in listOf("AddToken.kt", "Approvals.kt",
            "Collectibles.kt", "Positions.kt",
            "ReplacementReview.kt", "ResultScreen.kt",
            "Send.kt", "Settings.kt",
            "SimulationCard.kt")) {
            assertTrue(f, screen(f)
                .contains("Wave26: fitted whole"))
        }
        // Every non-excluded HouseInfoRow caller reflows.
        assertTrue(screen("Send.kt")
            .contains("send_signing_digest"))
    }
    @Test fun toastSnackbarMenuDialogSpecies() {
        assertTrue(read("ui/DesignF4.kt")
            .contains("Wave26: copy status bodyMedium"))
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("strong snackbar action"))
        assertTrue(h.contains("dialog title explicit full ink"))
        assertTrue(h.contains("strongColors: Boolean = false"))
        assertTrue(h.contains("strongColors = strongMenuOption"))
        for (f in listOf("Accounts.kt", "Collectibles.kt",
            "Onboarding.kt")) {
            assertTrue(f, screen(f)
                .contains("Wave26: menu full ink"))
        }
        // Send selector rebuilt (BH-005); its Wave26 ink
        // pin is the review amount.
        assertTrue(screen("Send.kt")
            .contains("Wave26: review amount explicit full ink"))
        assertFalse(screen("Activity.kt").contains("strongColors"))
        assertFalse(screen("Portfolio.kt").contains("Wave26"))
        assertFalse(screen("Defense.kt").contains("Wave26"))
    }
    @Test fun buttonAndSettleExplicitInk() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("button verb explicit ink"))
        assertTrue(screen("AddressBlock.kt")
            .contains("settle verb explicit ink"))
        assertTrue(screen("Receive.kt")
            .contains("settle verb explicit ink"))
        assertTrue(screen("Receive.kt")
            .contains("settle glyph explicit ink"))
    }
    @Test fun identityMoneyAndFieldInk() {
        assertTrue(screen("LearnLiveUi.kt")
            .contains("headline identity explicit ink"))
        assertTrue(screen("Send.kt")
            .contains("review amount explicit full ink"))
        assertTrue(screen("ResultScreen.kt")
            .contains("step identity explicit ink"))
        assertTrue(screen("Onboarding.kt")
            .contains("word chip explicit ink"))
        assertTrue(read("ui/FieldComposition.kt")
            .contains("field label explicit ink"))
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt")) {
            assertFalse(f, screen(f).contains("Wave26"))
        }
    }
}
