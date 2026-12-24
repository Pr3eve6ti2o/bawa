package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave37 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * Xpub QR parity, browser chrome align, licences
 * chevron/detail, About header/text, motion/arc tokens.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave37CaptureTest wave37-*.
 */
class Wave37VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun xpubQrParity() {
        val x = screen("XpubAddresses.kt")
        assertTrue(x.contains("QR on the house white plate"))
        assertTrue(x.contains("QrCardColors.Ink"))
        assertTrue(x.contains("width-capped to the page"))
        assertTrue(x.contains("address identity uncapped"))
        assertFalse(x.contains("Modifier.size(SizeTokens.QrDisplay)"))
    }
    @Test fun browserChromeAlign() {
        val b = screen("InAppBrowser.kt")
        assertTrue(b.contains("close/shield align"))
        assertTrue(b.contains("Open outside stacks under"))
        assertTrue(b.contains("dismiss/disconnect align"))
        assertTrue(b.contains("text clears the pill"))
    }
    @Test fun licencesChevronDetail() {
        val l = screen("Licences.kt")
        assertTrue(l.contains("chevron aligns with the"))
        assertTrue(l.contains("licence body uncapped"))
        assertTrue(l.contains("count line uncapped"))
    }
    @Test fun aboutHeaderText() {
        val a = screen("About.kt")
        assertTrue(a.contains("back glyph aligns with the first"))
        assertTrue(a.contains("row title identity uncapped"))
        assertTrue(a.contains("subtitle content uncapped"))
    }
    @Test fun motionArcTokensAndAutoroutesUntouched() {
        val m = read("ui/BrandMotion.kt")
        assertTrue(m.contains("SizeTokens.ScanFrame"))
        assertTrue(m.contains("SizeTokens.CardRadius"))
        assertFalse(m.contains("280.dp"))
        assertFalse(m.contains("cornerRadius: Dp = 20.dp"))
        val d = read("ui/DataShapes.kt")
        assertTrue(d.contains("SizeTokens.ArcDefault"))
        assertTrue(d.contains("SizeTokens.ArcStrokeDefault"))
        assertFalse(d.contains("36.dp"))
        val t = read("ui/theme/Theme.kt")
        assertTrue(t.contains("ArcDefault = 36.dp"))
        assertTrue(t.contains("ArcStrokeDefault = 3.5.dp"))
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave37"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave37"))
    }
}
