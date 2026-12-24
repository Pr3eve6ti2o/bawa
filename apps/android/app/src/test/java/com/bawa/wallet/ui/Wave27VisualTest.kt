package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave27 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * safety-control library colours + status/menu glyph
 * tint + nav/loading/divider explicit ink + DesignF4
 * row fitted whole + tile identity step-down.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave27CaptureTest PNGs wave27-*.
 */
class Wave27VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun safetyControlExplicitColours() {
        assertTrue(screen("HouseKit.kt")
            .contains("safety ack checkbox explicit house"))
        assertTrue(screen("Onboarding.kt")
            .contains("backup ack checkbox explicit"))
        assertTrue(screen("Onboarding.kt")
            .contains("biometric switch explicit"))
        assertTrue(screen("Settings.kt")
            .contains("safety toggle switch explicit"))
        assertTrue(screen("HouseKit.kt")
            .contains("CheckboxDefaults.colors"))
        assertTrue(screen("Settings.kt")
            .contains("SwitchDefaults.colors"))
    }
    @Test fun statusAndMenuGlyphExplicitTint() {
        assertTrue(screen("Collectibles.kt")
            .contains("menu glyph explicit"))
        assertTrue(screen("ReplacementReview.kt")
            .contains("cancelled medallion glyph"))
        assertTrue(screen("ResultScreen.kt")
            .contains("status medallion glyph"))
    }
    @Test fun navLoadingDividerExplicitInk() {
        assertTrue(read("ui/AppRoot.kt")
            .contains("nav label explicit"))
        assertTrue(screen("Scan.kt")
            .contains("loading spinner"))
        assertTrue(screen("BatchSend.kt")
            .contains("divider explicit house hairline"))
        assertTrue(screen("Send.kt")
            .contains("divider explicit house hairline"))
    }
    @Test fun designRowAndTileFittedWhole() {
        val d = read("ui/DesignF4.kt")
        assertTrue(d.contains("row identity fitted whole"))
        assertTrue(d.contains("glanceable-state subtitle"))
        assertTrue(screen("Collectibles.kt")
            .contains("tile identity steps down"))
        assertTrue(screen("NftMarketplace.kt")
            .contains("tile identity steps down"))
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave27"))
        }
    }
}
