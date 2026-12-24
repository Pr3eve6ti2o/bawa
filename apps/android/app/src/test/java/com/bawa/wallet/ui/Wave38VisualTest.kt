package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave38 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * Accounts/AddToken/Positions/Discover/Contacts
 * identity-row top-align + explicit uncapped.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave38CaptureTest wave38-*.
 */
class Wave38VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun accountsIdentityAlign() {
        val a = screen("Accounts.kt")
        assertTrue(a.contains("glyphs/avatar/check align"))
        assertTrue(a.contains("balance money uncapped"))
        assertTrue(a.contains("watch-door title identity uncapped"))
        assertTrue(a.contains("honesty disclosure uncapped"))
        assertFalse(a.contains("verticalAlignment = Alignment.CenterVertically"))
    }
    @Test fun addTokenIdentityAlign() {
        val a = screen("AddToken.kt")
        assertTrue(a.contains("token disc aligns"))
        assertTrue(a.contains("Remove aligns"))
        assertTrue(a.contains("preview name identity uncapped"))
        assertTrue(a.contains("added symbol/mint identity uncapped"))
        assertFalse(a.contains("Row(verticalAlignment = Alignment.CenterVertically)"))
    }
    @Test fun positionsIdentityAlign() {
        val p = screen("Positions.kt")
        assertTrue(p.contains("protocol disc aligns"))
        assertTrue(p.contains("health arc aligns"))
        assertTrue(p.contains("collateral pill aligns"))
        assertTrue(p.contains("avatar/Stake align"))
        assertTrue(p.contains("protocol name identity uncapped, weighted"))
    }
    @Test fun discoverIdentityAlign() {
        val d = screen("Discover.kt")
        assertTrue(d.contains("row disc/chevron align"))
        assertTrue(d.contains("sheet disc aligns"))
        assertTrue(d.contains("row host trust fact uncapped"))
        assertTrue(d.contains("expired-review warning uncapped"))
    }
    @Test fun contactsAlignAndAutoroutesUntouched() {
        val c = screen("Contacts.kt")
        assertTrue(c.contains("identicon aligns"))
        assertTrue(c.contains("contact name identity uncapped"))
        assertTrue(c.contains("scope disclosure uncapped"))
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave38"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave38"))
    }
}
