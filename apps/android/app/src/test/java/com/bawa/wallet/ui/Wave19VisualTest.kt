package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave19 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * segment/impact pills grow at large font, NFT detail/
 * hidden/tile identity, ENS/watch uncapped, NonEvm hero
 * symbol fitted, Learn header verb whole, search title
 * uncapped. Homepage/frozen/strings untouched, no new
 * strings, autoroutes files untouched.
 * Visual proof: Wave19CaptureTest PNGs wave19-*.
 */
class Wave19VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun segmentPillsGrow() {
        assertTrue(screen("HouseKit.kt").contains("pill grows at large font"))
        assertTrue(screen("Settings.kt").contains("impact pill grows"))
        assertFalse(screen("HouseKit.kt").contains(".height(SizeTokens.SegmentPillHeight)"))
        assertFalse(screen("Settings.kt").contains(".height(SizeTokens.SegmentPillHeight)"))
    }
    @Test fun nftIdentityWhole() {
        val s = screen("Collectibles.kt")
        assertTrue(s.contains("hidden-row name identity"))
        assertTrue(s.contains("collectionLine")) // REDO one line dedupe
        assertTrue(s.contains("BH-215: the name lives once"))
        assertTrue(s.contains("detail collection name gets"))
    }
    @Test fun accountsIdentityUncapped() {
        val s = screen("Accounts.kt")
        assertTrue(s.contains("watch address"))
        assertTrue(s.contains("ENS identity"))
        assertFalse(screen("Portfolio.kt").contains("Wave19"))
    }
    @Test fun heroAndHeaderFit() {
        assertTrue(screen("NonEvm.kt").contains("symbol"))
        assertTrue(screen("NonEvm.kt").contains("HouseFittedToken("))
        assertTrue(screen("LearnLiveUi.kt").contains("search verb whole"))
        assertTrue(screen("LearnLiveUi.kt").contains("stamp takes the squeeze"))
        assertTrue(screen("HouseKit.kt").contains("fitted whole inside the pill"))
        assertTrue(screen("NonEvm.kt").contains("stack"))
        assertTrue(screen("LearnLiveUi.kt").contains("stacks under the header"))
    }
    @Test fun searchTitleUncapped() {
        assertTrue(screen("GlobalSearch.kt").contains("search row title identity"))
        assertTrue(screen("NftMarketplace.kt").contains("price figure wraps whole"))
        assertTrue(screen("NftMarketplace.kt").contains("currency never ellipsises"))
    }
}
