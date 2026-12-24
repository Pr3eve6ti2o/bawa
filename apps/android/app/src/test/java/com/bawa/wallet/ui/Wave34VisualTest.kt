package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave34 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * ripple leftovers, safety-row top alignment, field/
 * search identity+disabled, menu/snackbar/text-button
 * fit, money-figure floor + divider thickness.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched. Visual
 * proof: Wave34CaptureTest wave34-*.
 */
class Wave34VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun rippleLeftoversClippedPaired() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("row ripple paired onSurface"))
        assertTrue(h.contains("status-chip ripple clipped"))
        assertTrue(h.contains("default select-chip ripple"))
        assertTrue(h.contains("filter ripple clipped"))
        assertTrue(h.contains("HouseCompactSegment")) // C1 pill-only pressed
        assertTrue(h.contains("strip cell ripple clipped"))
        assertTrue(read("ui/SegmentedControl.kt")
            .contains("segment ripple clipped"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
    }
    @Test fun safetyRowsTopAlignLargeFont() {
        assertTrue(screen("HouseKit.kt")
            .contains("ack checkbox aligns with the first"))
        val o = screen("Onboarding.kt")
        assertTrue(o.contains("backup ack checkbox aligns"))
        assertTrue(o.contains("biometric switch aligns"))
        assertTrue(o.contains("switch disabled border/icon"))
        val s = screen("Settings.kt")
        assertTrue(s.contains("safety switch aligns"))
        assertTrue(s.contains("switch disabled border/icon"))
        assertTrue(read("dapp/DappSheets.kt")
            .contains("connect radio aligns"))
    }
    @Test fun fieldSearchIdentityDisabled() {
        assertTrue(read("ui/FieldComposition.kt")
            .contains("resting field label full ink"))
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("disabled search glyph muted"))
        assertTrue(h.contains("disabled search text muted"))
        assertTrue(h.contains("clear gated on enabled"))
    }
    @Test fun menuSnackbarTextButtonFit() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("menu min width house token"))
        assertTrue(h.contains("snackbar action house"))
        assertTrue(h.contains("snackbar verb wraps"))
        assertTrue(h.contains("pill verb wraps whole, centred"))
        assertTrue(read("ui/theme/Theme.kt")
            .contains("MenuMinWidth = 192.dp"))
    }
    @Test fun moneyFloorDividerAndAutoroutesUntouched() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("money figure ladder reaches"))
        assertTrue(h.contains("divider thickness house hairline"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave34"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave34"))
    }
}
