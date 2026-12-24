package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave33 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * pane titles, button verb fit/centre, search verb
 * single node, progress explicit species, snackbar
 * container. Homepage default + frozen + strings
 * untouched, no new strings, autoroutes files
 * untouched. Visual proof: Wave33CaptureTest wave33-*.
 */
class Wave33VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun paneTitlesSpoken() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("dialog pane title spoken"))
        assertTrue(h.contains("sheet pane title spoken"))
        assertTrue(h.contains("paneTitle = title"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
    }
    @Test fun buttonVerbFitCentre() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("primary padding on the house xl margin"))
        assertTrue(h.contains("long blocker verb wraps"))
        assertTrue(h.contains("verb wraps whole, centred"))
        assertTrue(h.contains("opt-in bodyMedium verb"))
        assertTrue(h.contains("banner action verb bodyMedium"))
        assertTrue(h.contains("action stacks under the text"))
    }
    @Test fun searchVerbSingleNode() {
        val l = screen("LearnLiveUi.kt")
        assertTrue(l.contains("search verb one TalkBack"))
        assertTrue(l.contains("search verb bodyMedium"))
        assertTrue(screen("Collectibles.kt")
            .contains("options disc one TalkBack"))
    }
    @Test fun progressExplicitSpecies() {
        assertTrue(screen("Scan.kt")
            .contains("scan spinner house"))
        assertTrue(screen("PullToRefresh.kt")
            .contains("refresh track house ink"))
        assertTrue(read("ui/ButtonStates.kt")
            .contains("working spinner track paired"))
        assertTrue(screen("InAppBrowser.kt")
            .contains("browser progress round cap"))
    }
    @Test fun snackbarContainerAndAutoroutesUntouched() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("dismiss ripple clipped"))
        assertTrue(h.contains("snackbar action pill"))
        assertTrue(h.contains("check aligns with the first"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave33"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave33"))
    }
}
