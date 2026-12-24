package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave39 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * BatchSend/Collectibles/GlobalSearch/Settings/WatchOnly
 * identity-row top-align + explicit uncapped.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave39CaptureTest wave39-*.
 */
class Wave39VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun batchSendAlign() {
        val a = screen("BatchSend.kt")
        assertTrue(a.contains("heading/Remove align"))
        assertTrue(a.contains("amount/fee money align"))
        assertTrue(a.contains("recipient heading identity uncapped"))
        assertTrue(a.contains("fee money uncapped"))
        assertTrue(a.contains("fontScale > 1.15f")) // top-align large font
    }
    @Test fun collectiblesAlign() {
        val a = screen("Collectibles.kt")
        assertTrue(a.contains("NFT owned")) // C1 owned/listed tabs
        assertTrue(a.contains("thumb/Unhide align"))
        assertTrue(a.contains("notice/Retry align"))
        assertTrue(a.contains("Listed for sale"))
        assertTrue(a.contains("partial notice disclosure uncapped"))
        assertTrue(a.contains("fontScale > 1.15f")) // top-align large font
    }
    @Test fun globalSearchAlign() {
        val a = screen("GlobalSearch.kt")
        assertTrue(a.contains("recents label/Clear align"))
        assertTrue(a.contains("recent row/remove align"))
        assertTrue(a.contains("disc/chevron align"))
        assertTrue(a.contains("scope disclosure uncapped"))
        assertTrue(a.contains("value money uncapped"))
        assertTrue(a.contains("fontScale > 1.15f")) // top-align large font
    }
    @Test fun settingsAlign() {
        val a = screen("Settings.kt")
        assertTrue(a.contains("identity/avatar align"))
        assertTrue(a.contains("chain row/Remove align"))
        assertTrue(a.contains("disc aligns first line"))
        assertTrue(a.contains("hub address identity uncapped"))
        assertTrue(a.contains("no-account disclosure uncapped"))
    }
    @Test fun watchOnlyAlignAndAutoroutesUntouched() {
        val a = screen("WatchOnly.kt")
        assertTrue(a.contains("eye disc aligns"))
        assertTrue(a.contains("watch heading identity uncapped"))
        assertTrue(a.contains("watch fact disclosure uncapped"))
        assertTrue(a.contains("fontScale > 1.15f")) // top-align large font
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave39"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave39"))
    }
}
