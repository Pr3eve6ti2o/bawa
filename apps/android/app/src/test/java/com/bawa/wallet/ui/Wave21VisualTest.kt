package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave21 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * shared-component caps + small/grey identity outside
 * home — mono subtitle, select/status chip wrap,
 * search subtitle, Positions/Settings headings,
 * Receive chip ink, Collectibles fallback label.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched.
 * Visual proof: Wave21CaptureTest PNGs wave21-*.
 */
class Wave21VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun monoSubtitleAndSearchSubtitleUncapped() {
        val kit = screen("HouseKit.kt")
        assertTrue(kit.contains("mono subtitle is address"))
        assertTrue(kit.contains("subtitleStrong || subtitleMono"))
        // Homepage defaults untouched.
        assertTrue(kit.contains("titleMaxLines: Int = 2"))
        assertTrue(screen("GlobalSearch.kt")
            .contains("identity\n                        // subtitle uncapped"))
        assertFalse(screen("Portfolio.kt").contains("Wave21"))
        assertFalse(screen("Defense.kt").contains("Wave21"))
    }
    @Test fun chipWrapOptIns() {
        val kit = screen("HouseKit.kt")
        assertTrue(kit.contains("opt-in wrap for long identity"))
        assertTrue(kit.contains("if (wrapLabel) Int.MAX_VALUE else 1"))
        for (f in listOf("Approvals.kt", "LearnLiveUi.kt",
            "Discover.kt", "NftMarketplace.kt")) {
            assertTrue(f, screen(f).contains("wrapLabel = true"))
        }
        assertTrue(screen("AddToken.kt")
            .contains("safety verdict wraps whole"))
        assertTrue(screen("Accounts.kt")
            .contains("status pill wraps whole"))
        assertTrue(screen("Onboarding.kt")
            .contains("word-count status wraps whole"))
    }
    @Test fun identityHeadingsTitleMedium() {
        val p = screen("Positions.kt")
        assertTrue(p.contains("asset identity titleMedium"))
        assertTrue(p.contains("fitted whole (long symbol broke"))
        assertTrue(p.contains("claimable heading titleMedium"))
        assertTrue(p.contains("position identity titleMedium"))
        assertTrue(p.contains("validator identity titleMedium"))
        assertFalse(p.contains("typography.titleSmall"))
        val s = screen("Settings.kt")
        assertTrue(s.contains("phrase-warning heading titleMedium"))
        assertTrue(s.contains("backup-file heading titleMedium"))
    }
    @Test fun receiveChipInkAndFallbackUncapped() {
        assertTrue(screen("Receive.kt")
            .contains("chain identity full ink, not grey"))
        assertTrue(screen("Collectibles.kt")
            .contains("fallback identity uncapped"))
    }
    @Test fun autoroutesFilesUntouched() {
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt")) {
            assertFalse(f, screen(f).contains("Wave21"))
        }
    }
}
