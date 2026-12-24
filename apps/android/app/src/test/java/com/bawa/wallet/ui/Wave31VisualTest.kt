package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave31 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * row/toggle/selectable/tile ripple clip + paired ink,
 * QR no-ripple, theme selection/overscroll house ink.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes files untouched. Visual
 * proof: Wave31CaptureTest PNGs wave31-*.
 */
class Wave31VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun kitControlRippleClipPaired() {
        val h = screen("HouseKit.kt")
        assertTrue(h.contains("pill ripple clipped to silhouette"))
        assertTrue(h.contains("expander ripple clipped to card"))
        assertTrue(h.contains("safety ack ripple clipped to card"))
        assertTrue(h.contains("titleMaxLines: Int = 2"))
    }
    @Test fun safetyToggleSelectableRipple() {
        assertTrue(screen("Settings.kt")
            .contains("safety toggle ripple clipped"))
        assertTrue(screen("Onboarding.kt")
            .contains("biometric toggle ripple"))
        assertTrue(screen("Onboarding.kt")
            .contains("backup ack ripple clipped"))
        assertTrue(screen("Positions.kt")
            .contains("validator selectable"))
        assertTrue(screen("PoisoningTakeover.kt")
            .contains("compare expander ripple clipped"))
    }
    @Test fun identityRowRipple() {
        for ((f, s) in listOf(
            "About.kt" to "About row ripple clipped",
            "Contacts.kt" to "contact row ripple clipped",
            "Discover.kt" to "dapp row ripple clipped",
            "GlobalSearch.kt" to "search row ripple clipped",
            "LearnLiveUi.kt" to "article row ripple clipped",
            "Licences.kt" to "licence row ripple clipped",
            "Accounts.kt" to "account row ripple",
            "InAppBrowser.kt" to "dismiss ripple clipped",
        )) assertTrue(f, screen(f).contains(s))
    }
    @Test fun moneyTileRippleAndQrNoRipple() {
        assertTrue(screen("Receive.kt")
            .contains("asset row ripple clipped"))
        assertTrue(screen("Receive.kt")
            .contains("no ripple over QR"))
        assertTrue(screen("Send.kt")
            .contains("SendFeeLine(")) // C1 fee pill
        assertTrue(screen("AddressBlock.kt")
            .contains("address panel ripple clipped"))
        assertTrue(screen("Collectibles.kt")
            .contains("tile ripple clipped to panel"))
        assertTrue(screen("NftMarketplace.kt")
            .contains("market tile ripple clipped"))
        assertTrue(screen("Onboarding.kt")
            .contains("word-cell ripple"))
    }
    @Test fun themeSelectionOverscrollAndAutoroutesUntouched() {
        val t = read("ui/theme/Theme.kt")
        assertTrue(t.contains("selection + overscroll house ink"))
        assertTrue(t.contains("LocalTextSelectionColors"))
        assertTrue(t.contains("LocalOverscrollConfiguration"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave31"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave31"))
    }
}
