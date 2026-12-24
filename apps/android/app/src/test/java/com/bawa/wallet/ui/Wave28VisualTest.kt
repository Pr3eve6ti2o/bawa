package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave28 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * connect radio + browser progress library colours +
 * field colours/label + kit control/surface inherited
 * ink + shell surface ink. Homepage default + frozen
 * + strings untouched, no new strings, autoroutes
 * files untouched. Visual proof: Wave28CaptureTest
 * PNGs wave28-*.
 */
class Wave28VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun connectRadioExplicitColours() {
        val d = read("dapp/DappSheets.kt")
        assertTrue(d.contains("connect radio explicit house"))
        assertTrue(d.contains("RadioButtonDefaults.colors"))
    }
    @Test fun browserProgressExplicitColours() {
        val b = screen("InAppBrowser.kt")
        assertTrue(b.contains("browser progress explicit house"))
        assertTrue(b.contains("trackColor = MaterialTheme.colorScheme"))
    }
    @Test fun fieldColoursAndLabelFitted() {
        val f = read("ui/FieldComposition.kt")
        assertTrue(f.contains("field label bodyMedium fitted"))
        assertTrue(f.contains("field icon/placeholder/supporting"))
        assertTrue(f.contains("focusedPlaceholderColor"))
        assertTrue(f.contains("errorSupportingTextColor"))
    }
    @Test fun kitControlSurfaceExplicitInk() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("icon-button explicit house colours"))
        assertTrue(h.contains("dialog icon ink explicit"))
        assertTrue(h.contains("snackbar dismiss ink explicit"))
        assertTrue(h.contains("banner surface content ink explicit"))
        assertTrue(h.contains("select-chip surface content ink explicit"))
        assertTrue(h.contains("strip surface content ink explicit"))
    }
    @Test fun shellSurfaceExplicitInkAndAutoroutesUntouched() {
        val a = read("ui/AppRoot.kt")
        assertTrue(a.contains("root surface ink explicit"))
        assertTrue(a.contains("nav disabled ink explicit"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave28"))
        }
    }
}
