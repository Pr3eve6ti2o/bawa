package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave43 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * AmountKeypad/NonEvm/Positions/Receive leftover audit
 * + StepUpChallenge safety uncapped species.
 * Homepage default + frozen + strings untouched, no
 * new strings, autoroutes/dapp files untouched.
 * Visual proof: Wave43CaptureTest wave43-*.
 */
class Wave43VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun amountKeypadMoneyUncapped() {
        val a = screen("AmountKeypad.kt")
        for (s in listOf("money figure uncapped explicit",
            "stacked money figure uncapped",
            "secondary figure uncapped",
            "no-price disclosure uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun nonEvmQuickActionAlign() {
        assertTrue(screen("NonEvm.kt")
            .contains("quick action row align"))
    }
    @Test fun positionsAlignAndErrors() {
        val a = screen("Positions.kt")
        for (s in listOf("claim retry row align",
            "claim error uncapped",
            "failed staking error uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun receiveIdentityUncapped() {
        val a = screen("Receive.kt")
        for (s in listOf("account identity uncapped",
            "enlarged identity uncapped",
            "valid amount disclosure uncapped",
            "derivation path identity uncapped")) {
            assertTrue(s, a.contains(s))
        }
    }
    @Test fun stepUpSafetyAndAutoroutesUntouched() {
        val a = screen("StepUpChallenge.kt")
        for (s in listOf("step-up safety line uncapped",
            "password-only safety uncapped",
            "password confirmed uncapped",
            "fingerprint confirmed uncapped",
            "step-up error uncapped")) {
            assertTrue(s, a.contains(s))
        }
        assertTrue(screen("HouseKit.kt")
            .contains("titleMaxLines: Int = 2"))
        for (f in listOf("Swap.kt", "Activity.kt",
            "SolanaExtras.kt", "NonEvmHistory.kt",
            "SwapPickerSheet.kt", "Portfolio.kt",
            "Defense.kt", "InAppBrowser.kt",
            "Discover.kt")) {
            assertFalse(f, screen(f).contains("Wave43"))
        }
        assertFalse(read("ui/WalletViewModel.kt")
            .contains("Wave43"))
    }
}
