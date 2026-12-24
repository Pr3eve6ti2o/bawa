package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * NFT-TOUR defects (17 Dec 2026, NFT-TOUR-RESULTS.md):
 * D1 watch-only NFT send gate, D3 gallery viewport, D7
 * cold-start auto-open wiring, auto-lock grammar. The
 * behavioural halves live in WatchSessionPolicyTest (D7
 * policy), NftRouteFixTest (D2 monotonic publish) and
 * ReceiveAssetsTest (Receive default); these source pins
 * hold the Compose wiring those policies depend on.
 */
class NftTourFixesTest {

    private fun mainFile(rel: String): String {
        val a = File("src/main/java/com/bawa/wallet/$rel")
        val b = File("app/src/main/java/com/bawa/wallet/$rel")
        return (if (a.exists()) a else b).readText()
    }

    @Test
    fun nftDetailGatesSendForWatchOnly() {
        val src = mainFile("ui/screens/Collectibles.kt")
        // The screen reads the watch session and passes it in.
        assertTrue(src.contains("val watching by vm.watchAccount.collectAsState()"))
        assertTrue(src.contains("watchName = watching?.name"))
        // The send section is replaced by the shared
        // view-only notice (the Approvals gate), and the
        // pinned Send jump is gated too — no form, no swipe.
        assertTrue(src.contains("if (watchName != null) {"))
        assertTrue(src.contains("WatchOnlyNoticeContent(watchName)"))
        assertTrue(
            src.contains(
                "if (item.isSendable && watchName == null && " +
                    "detailScroll.canScrollForward)",
            ),
        )
    }

    @Test
    fun collectiblesCollapsesHomeHeroAndActions() {
        val src = mainFile("ui/screens/Portfolio.kt")
        // Hero (balance/PnL/allocation) and quick actions
        // collapse on Collectibles so the grid gets the
        // majority viewport; account chip + tabs stay.
        assertEquals(
            2,
            src.split("currentSegment != PortfolioSegment.COLLECTIBLES")
                .size - 1,
        )
        assertTrue(src.contains("NFT-TOUR D3 hero collapse"))
        assertTrue(src.contains("NFT-TOUR D3 actions collapse"))
    }

    @Test
    fun unlockAutoOpensOnlyThroughConsumeOnceGate() {
        val unlock = mainFile("ui/screens/Unlock.kt")
        assertTrue(unlock.contains("vm.consumeAutoOpenNoPassword()"))
        val vm = mainFile("ui/WalletViewModel.kt")
        assertTrue(vm.contains("WatchSessionPolicy.autoOpenNoPassword("))
        // The wrapped-password open itself still refuses
        // when a password is required (unchanged funnel).
        assertTrue(vm.contains("if (_passwordUnlockRequired.value) {"))
    }

    @Test
    fun autoLockGrammarIsSingularForOne() {
        // SA-01 batch 4: grammar lives in the plurals
        // resource (EN "1 minute" / "%d minutes", ES paired),
        // not the deleted autoLockMinutesLabel helper.
        val resA = File("src/main/res/values/strings.xml")
        val resB = File("app/src/main/res/values/strings.xml")
        val en = (if (resA.exists()) resA else resB).readText()
        assertTrue(en.contains("settings_auto_lock_minutes"))
        assertTrue(en.contains("<item quantity=\"one\">%d minute</item>"))
        assertTrue(en.contains("<item quantity=\"other\">%d minutes</item>"))
        val settings = mainFile("ui/screens/Settings.kt")
        assertFalse(settings.contains("\"\$lockMinutes minutes\""))
        assertTrue(settings.contains("R.plurals.settings_auto_lock_minutes"))
        assertFalse(settings.contains("autoLockMinutesLabel"))
    }
}
