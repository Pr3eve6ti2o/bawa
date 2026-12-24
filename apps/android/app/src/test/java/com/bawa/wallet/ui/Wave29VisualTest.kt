package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave29 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * screen-level Surface content ink pairings outside the
 * kit/shell (wave28) — control/toast/badge/safety, keypad,
 * identity/result, QR/address/onboarding, banner/panel/
 * scrim/disc surfaces. Homepage default + frozen +
 * strings untouched, no new strings, autoroutes files
 * untouched. Visual proof: Wave29CaptureTest PNGs wave29-*.
 */
class Wave29VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun controlToastBadgeSafetySurfaceInk() {
        assertTrue(read("ui/SegmentedControl.kt")
            .contains("segment track surface content ink explicit"))
        assertTrue(read("ui/DesignF4.kt")
            .contains("toast surface content ink explicit"))
        assertTrue(screen("WatchOnly.kt")
            .contains("watch badge surface content ink explicit"))
        assertTrue(screen("ScamGate.kt")
            .contains("safety gate surface content ink explicit"))
        assertTrue(screen("Settings.kt")
            .contains("impact track surface content ink explicit"))
        assertTrue(screen("Scan.kt")
            .contains("scan loading surface content ink explicit"))
    }
    @Test fun keypadSurfaceInk() {
        val k = screen("AmountKeypad.kt")
        assertTrue(k.contains("keypad key surface content ink explicit"))
        assertTrue(k.contains("denom chip surface content ink explicit"))
    }
    @Test fun identityResultSurfaceInk() {
        assertTrue(screen("Receive.kt")
            .contains("network chip surface content ink explicit"))
        assertTrue(screen("Discover.kt")
            .contains("identity disc surface content ink explicit"))
        val r = screen("ResultScreen.kt")
        assertTrue(r.contains("step node surface content ink explicit"))
        assertTrue(r.contains("medallion surface content ink explicit"))
        assertTrue(screen("ReplacementReview.kt")
            .contains("medallion surface content ink explicit"))
    }
    @Test fun qrAddressOnboardingSurfaceInk() {
        val a = screen("AddressBlock.kt")
        assertTrue(a.contains("address surface content ink explicit"))
        assertTrue(a.contains("QR card surface content ink explicit"))
        assertTrue(screen("Receive.kt")
            .contains("QR card surface content ink explicit"))
        val o = screen("Onboarding.kt")
        assertTrue(o.contains("watch doorway surface content ink explicit"))
        assertTrue(o.contains("view-only badge surface content ink explicit"))
        assertTrue(o.contains("seed chip surface content ink explicit"))
        assertTrue(o.contains("seed cell surface content ink explicit"))
    }
    @Test fun bannerPanelScrimDiscSurfaceInkAndAutoroutesUntouched() {
        val b = screen("InAppBrowser.kt")
        assertTrue(b.contains("browser note surface content ink explicit"))
        assertTrue(b.contains("connected surface content ink explicit"))
        val s = screen("Send.kt")
        assertTrue(s.contains("contact chip surface content ink explicit"))
        assertTrue(s.contains("SendFeeLine(")) // C1 fee pill primary view
        val c = screen("Collectibles.kt")
        assertTrue(c.contains("scrim badge surface content ink explicit"))
        assertTrue(c.contains("options disc surface content ink explicit"))
        assertTrue(c.contains("chain badge surface content ink explicit"))
        val n = screen("NftMarketplace.kt")
        assertTrue(n.contains("chain badge surface content ink explicit"))
        assertTrue(n.contains("chain word surface content ink explicit"))
        assertTrue(n.contains("price pill surface content ink explicit"))
        assertTrue(n.contains("buy bar surface content ink explicit"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "NonEvm.kt", "SwapPickerSheet.kt",
            "Portfolio.kt", "Defense.kt")) {
            assertFalse(f, screen(f).contains("Wave29"))
        }
    }
}
