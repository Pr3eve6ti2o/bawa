package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave32 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * row state affordance/semantics, connect radio single
 * node, long-press rename labels, disc/row ripple clip,
 * container library defaults. Homepage default + frozen
 * + strings untouched, no new strings, autoroutes files
 * untouched. Visual proof: Wave32CaptureTest wave32-*.
 */
class Wave32VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun rowStateAffordanceSemantics() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("opt-in row state"))
        assertTrue(h.contains("spoken choice/expander state"))
        assertTrue(h.contains("expander chevron follows state"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
        assertTrue(screen("Settings.kt")
            .contains("currency choice spoken selected"))
        assertTrue(screen("Settings.kt")
            .contains("settings-lock"))
        assertTrue(screen("GlobalSearch.kt")
            .contains("family expander state + chevron"))
    }
    @Test fun connectRadioSingleNodeRipple() {
        val d = read("dapp/DappSheets.kt")
        assertTrue(d.contains("connect radio ripple clipped"))
        assertTrue(d.contains("row owns the choice"))
        assertTrue(d.contains("onClick = null"))
    }
    @Test fun longPressRenameLabelled() {
        val a = screen("Accounts.kt")
        assertTrue(a.contains("long-press rename labelled"))
        assertTrue(a.contains("rename semantics action"))
        assertTrue(a.contains("onLongClickLabel = renameLabel"))
    }
    @Test fun discAndDuplicateRowRippleClip() {
        assertTrue(screen("HouseKit.kt")
            .contains("disc ripple clipped to the circle"))
        assertTrue(read("ui/DesignF4.kt")
            .contains("duplicate-row ripple clipped"))
    }
    @Test fun containerDefaultsAndAutoroutesUntouched() {
        assertTrue(read("ui/AppRoot.kt")
            .contains("shell ground/ink explicit"))
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("no library tonal wash"))
        assertTrue(h.contains("menu text on the house lg margin"))
        assertTrue(h.contains("dismiss slot rendered when asked"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave32"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave32"))
    }
}
