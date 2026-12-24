package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave17 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * HouseRow identity subtitles body strength at non-home
 * callers (HouseRow default + Portfolio untouched, so the
 * home Positions subtitle is unchanged), identity badges
 * raised, browser shield / FromToArrow / expired dash
 * full ink. Frozen/strings untouched, no new strings.
 * Visual proof: Wave17CaptureTest PNGs wave17-*.
 */
class Wave17VisualTest {
    private fun screen(name: String): String {
        val a = File("src/main/java/com/bawa/wallet/ui/screens/$name")
        val b = File("app/src/main/java/com/bawa/wallet/ui/screens/$name")
        return (if (a.exists()) a else b).readText()
    }
    @Test fun identitySubtitlesStrong() {
        assertTrue(screen("Contacts.kt").contains("address/count identity"))
        assertTrue(screen("GlobalSearch.kt").contains("host trust identity"))
        assertTrue(screen("NonEvmHistory.kt").contains("chain/hash identity"))
        assertTrue(screen("Send.kt").contains("Selected state subtitle"))
        assertTrue(screen("Settings.kt").contains("safety/trust subtitle"))
        assertTrue(screen("SolanaExtras.kt").contains("commission/stake subtitle"))
        // Homepage species unchanged: default still opt-in.
        assertTrue(screen("HouseKit.kt").contains("subtitleStrong: Boolean = false"))
        assertFalse(screen("Portfolio.kt").contains("Wave17"))
        assertTrue(screen("HouseKit.kt").contains("long-token strong"))
    }
    @Test fun identityBadgesRaised() {
        assertFalse(screen("Collectibles.kt").contains("labelMedium"))
        assertTrue(screen("Collectibles.kt").contains("video badge labelLarge"))
        assertTrue(screen("GlobalSearch.kt").contains("NFT id identity"))
        assertTrue(screen("NftMarketplace.kt").contains("chain badge labelLarge"))
        assertTrue(screen("Swap.kt").contains("Best mark labelLarge"))
    }
    @Test fun trustMarksFullInk() {
        assertTrue(screen("InAppBrowser.kt").contains("HTTPS trust mark full ink"))
        assertFalse(screen("InAppBrowser.kt").contains("onSurfaceVariant"))
        assertTrue(screen("Widgets.kt").contains("direction arrow full ink"))
        assertTrue(screen("Swap.kt").contains("expired dash full ink"))
    }
}
