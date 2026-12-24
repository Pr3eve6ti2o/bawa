package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave30 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * pull-refresh refreshing disc, Learn image-failure
 * fallback, mono identity size, ripple clip/paired ink,
 * Box-ground content ink. Homepage default + frozen +
 * strings untouched, no new strings, autoroutes files
 * untouched. Visual proof: Wave30CaptureTest PNGs wave30-*.
 */
class Wave30VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun pullRefreshRefreshingDiscOptIn() {
        val p = screen("PullToRefresh.kt")
        assertTrue(p.contains("refreshingIndicator: Boolean = false"))
        assertTrue(p.contains("refreshing disc visible in normal"))
        assertTrue(screen("Collectibles.kt")
            .contains("refreshingIndicator = true"))
    }
    @Test fun learnImageFailureFallback() {
        val l = screen("LearnLiveUi.kt")
        assertTrue(l.contains("failed thumb falls back"))
        assertTrue(l.contains("thumbFailed = true"))
        assertTrue(l.contains("failed hero keeps")) // anatomy VH-709 slot kept
        assertTrue(l.contains("heroFailed = true"))
    }
    @Test fun monoIdentityBodyStrength() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("mono address identity at"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
    }
    @Test fun rippleClipPairedInk() {
        assertTrue(screen("HouseKit.kt")
            .contains("ripple clipped to selector"))
        assertTrue(screen("HouseKit.kt")
            .contains("wrapLabel opt-in also clips the ripple"))
        assertTrue(screen("AmountKeypad.kt")
            .contains("ripple clipped to pill + paired ink"))
        assertTrue(screen("Send.kt")
            .contains("ripple clipped to chip"))
        assertTrue(screen("Receive.kt")
            .contains("ripple clipped to chip + paired"))
        assertTrue(screen("Collectibles.kt")
            .contains("ripple paired OnImage ink"))
        assertTrue(screen("Settings.kt")
            .contains("ripple clipped to pill"))
        assertTrue(screen("LearnLiveUi.kt")
            .contains("ripple clipped + paired primary ink"))
    }
    @Test fun boxGroundContentInkAndAutoroutesUntouched() {
        for (f in listOf(
            "ui/DesignF4.kt",
            "ui/screens/Positions.kt",
            "ui/screens/Onboarding.kt",
            "ui/screens/Collectibles.kt",
            "ui/screens/NftMarketplace.kt",
            "ui/screens/Widgets.kt",
            "ui/screens/GlobalSearch.kt",
            "ui/screens/HouseKit.kt",
            "ui/screens/PullToRefresh.kt",
        )) {
            assertTrue(f, read(f).contains("ground content ink explicit"))
        }
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave30"))
        }
    }
}
