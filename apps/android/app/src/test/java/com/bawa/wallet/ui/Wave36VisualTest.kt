package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave36 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * NonEvm QR/settle parity, search/picker, Discover
 * scan/fade, art/gate tokens, safety/quiz fit.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave36CaptureTest wave36-*.
 */
class Wave36VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun nonEvmQrSettleParity() {
        val n = screen("NonEvm.kt")
        assertTrue(n.contains("QR plate content ink explicit"))
        assertTrue(n.contains("enlarged plate ink explicit"))
        assertTrue(n.contains("QR width-capped"))
        assertTrue(n.contains("enlarged QR width-capped"))
        assertTrue(n.contains("no ripple over QR modules"))
        assertTrue(n.contains("receive_enlarge_qr"))
        assertTrue(n.contains("settle verb titleMedium"))
        assertFalse(n.contains("Text(stringResource(R.string.common_copied))"))
    }
    @Test fun searchPickerExplicit() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("search glyph/clear align"))
        assertTrue(h.contains("menu option explicit"))
        assertTrue(h.contains("LocalContentColor.current"))
        assertFalse(h.contains("Text(option)"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
    }
    @Test fun discoverScanFade() {
        val d = screen("Discover.kt")
        assertTrue(d.contains("scan aligns with the first"))
        assertTrue(d.contains("fade spans the chip row"))
        assertTrue(d.contains("fillMaxHeight()"))
    }
    @Test fun artGateTokens() {
        val w = screen("Widgets.kt")
        assertTrue(w.contains("SizeTokens.MascotArt,"))
        assertTrue(w.contains("SizeTokens.MascotArtSmall)"))
        assertTrue(w.contains("SizeTokens.ArrowWidth"))
        assertFalse(w.contains("160.dp"))
        assertFalse(w.contains("96.dp"))
        assertTrue(screen("ScamGate.kt")
            .contains("SizeTokens.GateButtonHeight"))
        val t = read("ui/theme/Theme.kt")
        assertTrue(t.contains("MascotArt = 160.dp"))
        assertTrue(t.contains("GateButtonHeight = 52.dp"))
    }
    @Test fun safetyQuizFitAndAutoroutesUntouched() {
        assertTrue(screen("HouseKit.kt")
            .contains("ack label wraps in the width"))
        assertTrue(screen("ScamGate.kt")
            .contains("bullet words wrap in the width"))
        val o = screen("Onboarding.kt")
        assertTrue(o.contains("ack label wraps in the width"))
        assertTrue(o.contains("quiz word centred"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave36"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave36"))
    }
}
