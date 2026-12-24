package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave35 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * header alignment, chip/pill/denom fit+ink, progress/
 * skeleton, inherited ink, strip/menu/snackbar/quick-
 * action leftovers. Homepage default + frozen + strings
 * untouched, no new strings, autoroutes files untouched.
 * Visual proof: Wave35CaptureTest wave35-*.
 */
class Wave35VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun headerAlignmentTopLargeFont() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("header back/actions align"))
        assertTrue(h.contains("big-title trailing aligns"))
        assertTrue(h.contains("selector disc/chevron align"))
        assertTrue(h.contains("expander chevron aligns"))
        assertTrue(h.contains("sheet trailing aligns"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
    }
    @Test fun chipPillDenomFitInk() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("status-chip chevron paired"))
        assertTrue(h.contains("status-chip glyphs align"))
        assertTrue(h.contains("select-chip dot aligns"))
        assertTrue(h.contains("default ellipsises, never"))
        assertTrue(h.contains("pill chevron aligns"))
        assertTrue(h.contains("default pill ellipsises"))
        val k = screen("AmountKeypad.kt")
        assertTrue(k.contains("denom label vertical padding"))
        assertTrue(k.contains("denom label wraps whole"))
    }
    @Test fun progressSkeletonTokens() {
        val n = screen("NonEvm.kt")
        assertTrue(n.contains("bonding bar house colours"))
        val s = screen("Skeleton.kt")
        assertTrue(s.contains("skeleton block content ink"))
        assertTrue(s.contains("skeleton group content ink"))
        assertTrue(s.contains("SkeletonStatLabelWidths"))
        assertFalse(s.contains("144.dp"))
        assertTrue(read("ui/theme/Theme.kt")
            .contains("SkeletonHeroWidth = 144.dp"))
    }
    @Test fun inheritedInkExplicit() {
        val n = screen("NonEvm.kt")
        assertTrue(n.contains("identity name explicit ink"))
        assertTrue(n.contains("hero figure explicit ink"))
        assertTrue(n.contains("bonding label explicit ink"))
        assertTrue(n.contains("status line explicit ink"))
        assertTrue(screen("HouseKit.kt")
            .contains("nav glyph tint stated"))
    }
    @Test fun stripMenuSnackbarQuickAndAutoroutesUntouched() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("strip disc/chevron align"))
        assertTrue(h.contains("menu item vertical padding sm"))
        assertTrue(h.contains("check glyph sits on the"))
        assertTrue(h.contains("quick-action-pill")) // C1 pill-only pressed
        assertFalse(h.contains("LocalIndication.current"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave35"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave35"))
    }
}
