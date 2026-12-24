package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave41 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * Approvals/More/NftMarketplace/Unlock/ScamGate
 * implicit Row-centre top-align + explicit uncapped.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave41CaptureTest wave41-*.
 */
class Wave41VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun approvalsAlign() {
        val a = screen("Approvals.kt")
        assertTrue(a.contains("approvals-chain-selector")) // C3 selector row
        assertTrue(a.contains("caveat notice disclosure uncapped"))
    }
    @Test fun moreAlign() {
        val a = screen("More.kt")
        assertTrue(a.contains("quick tile row align"))
        assertTrue(a.split("quick tile row align").size - 1 == 3)
    }
    @Test fun nftMarketAlign() {
        val a = screen("NftMarketplace.kt")
        assertTrue(a.contains("market chip row align"))
        // C1: redirect chips removed (undisplayable chains).
        assertFalse(a.contains("nft-market-redirect-"))
        assertTrue(a.contains("listing grid row align"))
        assertTrue(a.contains("listed heading identity uncapped"))
        assertTrue(a.contains("Wave19: price figure wraps whole"))
    }
    @Test fun unlockAlign() {
        val a = screen("Unlock.kt")
        assertTrue(a.contains("recovery disc/text align"))
        assertTrue(a.contains("recovery safety disclosure uncapped"))
        assertTrue(a.contains("replace warning safety uncapped"))
    }
    @Test fun scamGateAlignAndAutoroutesUntouched() {
        val a = screen("ScamGate.kt")
        assertTrue(a.contains("gate bullet align first line"))
        assertTrue(a.contains("gate bullet safety disclosure uncapped"))
        assertTrue(a.contains(
            "Row(verticalAlignment = Alignment.Top)"))
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave41"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave41"))
    }
}
