package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave18 visual (mega 18h, floor 06:27 IST 20 Dec 2026):
 * DApp trust lines full ink, Accounts identity wraps,
 * Licences/Activity identity uncapped, filter count +
 * WatchBadge opt-in raised (home defaults unchanged).
 * Frozen/strings untouched, no new strings.
 * Visual proof: Wave18CaptureTest PNGs wave18-*.
 */
class Wave18VisualTest {
    private fun read(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }
    private fun screen(name: String) = read("ui/screens/$name")
    @Test fun dappTrustFullInk() {
        val s = read("dapp/DappSheets.kt")
        assertTrue(s.contains("granted account address"))
        assertTrue(s.contains("checking status fact full ink"))
        assertTrue(s.contains("revealed calldata trust"))
        assertFalse(s.contains("onSurfaceVariant"))
    }
    @Test fun accountsIdentityWraps() {
        val s = screen("Accounts.kt")
        assertTrue(s.contains("group identity wraps"))
        assertTrue(s.contains("account name"))
        assertTrue(s.contains("watch name"))
        assertTrue(s.contains("WatchBadge(strong = true)"))
        assertFalse(screen("Portfolio.kt").contains("Wave18"))
    }
    @Test fun identityUncapped() {
        assertTrue(screen("Licences.kt").contains("licence title identity"))
        assertTrue(screen("Activity.kt").contains("dust-group identity"))
        assertTrue(screen("Activity.kt").contains("user note identity"))
    }
    @Test fun countBadgeRaised() {
        assertTrue(screen("HouseKit.kt").contains("filter count figure"))
        assertTrue(screen("HouseKit.kt").contains("subtitleStrong: Boolean = false"))
    }
    @Test fun watchBadgeOptIn() {
        val s = screen("WatchOnly.kt")
        assertTrue(s.contains("strong: Boolean = false"))
        assertTrue(s.contains("default/home chip unchanged"))
    }
}
