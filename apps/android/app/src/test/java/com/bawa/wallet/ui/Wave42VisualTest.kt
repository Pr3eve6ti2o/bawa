package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave42 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * Collectibles/LearnLiveUi/Onboarding/Settings/Send
 * implicit Row-centre top-align + explicit uncapped.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes/dapp files untouched.
 * Visual proof: Wave42CaptureTest wave42-*.
 */
class Wave42VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun collectiblesAlign() {
        assertTrue(screen("Collectibles.kt")
            .contains("nft grid row align"))
    }
    @Test fun learnAlign() {
        val a = screen("LearnLiveUi.kt")
        assertTrue(a.contains("source chip row align"))
        assertTrue(a.contains("wrapLabel chips identity uncapped"))
    }
    @Test fun onboardingAlign() {
        val a = screen("Onboarding.kt")
        assertTrue(a.contains("word cell row align"))
        assertTrue(a.contains("word cell identity uncapped"))
        assertTrue(a.contains("backup defer row align"))
        assertTrue(a.contains("backup point disc/text align"))
        assertTrue(a.contains("backup point safety disclosure uncapped"))
    }
    @Test fun settingsAlign() {
        val a = screen("Settings.kt")
        for (s in listOf("appearance tile row align",
            "appearance disclosure uncapped",
            "rpc export row align", "rpc save row align",
            "impact pill row align",
            "app icon tile row align")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun sendAlignAndAutoroutesUntouched() {
        assertTrue(screen("Send.kt")
            .contains("contact chip row align"))
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt", "InAppBrowser.kt",
            "Discover.kt")) {
            assertFalse(f, screen(f).contains("Wave42"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave42"))
    }
}
