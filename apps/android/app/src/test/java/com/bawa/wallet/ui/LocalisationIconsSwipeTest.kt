package com.bawa.wallet.ui

import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.EmptyScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** CMP-06/R16 + RSRCH-169/227/232/239 (11 Dec 2026). */
class LocalisationIconsSwipeTest {

    private fun resDir(): File {
        val candidates = listOf(
            File("app/src/main/res"),
            File("src/main/res"),
            File("../app/src/main/res"),
        )
        return candidates.first { it.isDirectory }
    }

    private fun keys(path: String): Set<String> =
        Regex("""<(?:string|plurals) name="([^"]+)"""")
            .findAll(File(resDir(), path).readText())
            .map { it.groupValues[1] }.toSet()

    @Test fun englishOnlyCatalogue() {
        // BH-S15: English-only (17 Dec) — no values-es.
        val en = keys("values/strings.xml")
        assertFalse(File(resDir(), "values-es/strings.xml").exists())
        // 1008 keys (994 strings + 14 plurals): batch3 SA-01
        // slice added 92 strings + 1 plurals (Unlock/
        // Onboarding) over batch2's 288, batch4 added 136
        // strings + 1 plurals (Settings/Swap), batch5 added
        // 146 strings + 1 plurals (Send/Positions), batch6
        // added 106 strings (NonEvm), batch7 added 237
        // (SolanaExtras/NonEvmHistory/Portfolio), batch8
        // added 147 (ScamGate/WatchOnly/Accounts/Activity/
        // BatchSend), batch9 added 163 (Result/SwapPicker/
        // Collectibles/Discover/GlobalSearch/More/Receive),
        // batch10 added 90 (LearnLiveUi/AddToken/
        // ReplacementReview/Contacts), batch11 added 58
        // (AmountKeypad/Approvals/AddressBlock/InAppBrowser/
        // PoisoningTakeover/SimulationCard), batch12 added 43
        // (XpubAddresses/Scan/StepUpChallenge/Widgets/
        // AllowlistGate/ChainDirectoryPicker/HouseKit/About/
        // PullToRefresh), batch13 added 27 (policy-fed
        // SendErrorPresentation/CleanErrors/ImpactPolicy
        // lines + CleanErrors subjects), parity kept.
        // Exact pin so any future key deletion/addition
        // moves the count deliberately; assertEquals above
        // is the parity guard itself.
        assertEquals("migrated surface count", 1747, en.size) // spec 23 Dec +11 send/news strings // anatomy +1 accounts_group_count plurals // fixall A-G recount: 1702 strings + 26 plurals, EN-only // REDO +18 -2 // +24 C3 accounts/network/approvals/positions/appearance keys EN+ES, +3 C2 additional/mini/news-up-to-date keys EN+ES (discover_learn Learn->News value-only), +8 C1 swap/NFT/send/batch keys EN+ES, +1 ES parity for portfolio_hide_token_text (EN-only from W1/W2 hide dialog) // +31 executable-autoroutes (estimate/comparison/TON swap/Jupiter swipe, EN/ES parity) // -2 orphaned collectibles_price/marketplace EN+ES (Integration2) // +8 Wave3 cross destination review // +2 connect chip (connect3h) // +4 family (batch2), +28 net route/token-detail (batch3), +6 NFT notice (batch4 minor12h), +1 family spoken (batch7), +3 too-new/hide-token (batch8), +15 mega integration (NFT marketplace 12 + bonding 2 + cross-swap/Learn net 1; EN/ES parity exact, integration 19 Dec)
    }

    @Test fun iconPairsCompleteAndDistinct() {
        assertTrue("16-20+ pairs", AppIcons.PAIRS.size >= 20)
        for ((name, pair) in AppIcons.PAIRS) {
            assertTrue(name, pair.first.name.isNotBlank())
            assertTrue(name, pair.second.name.isNotBlank())
            assertFalse("$name outline/solid identical", pair.first === pair.second)
        }
        // Nav + hub glyphs are in the inventory.
        for (name in listOf("wallet", "send", "swap", "receive", "settings",
            "link", "explore", "palette", "currency", "globe", "bell")) {
            assertTrue(name, name in AppIcons.PAIRS)
        }
    }

    @Test fun swipeRowPolicyThresholdAndClamp() {
        assertEquals(96, SwipeRowPolicy.REVEAL_DP)
        assertTrue(SwipeRowPolicy.REVEAL_DP >= 48)
        assertFalse(SwipeRowPolicy.snappedOpen(-47f))
        assertTrue(SwipeRowPolicy.snappedOpen(-48f))
        assertEquals(-96f, SwipeRowPolicy.clamped(-200f))
        assertEquals(0f, SwipeRowPolicy.clamped(20f))
    }

    @Test fun emptySceneSetComplete() {
        // R3 (gap #6): + BALANCE/OFFLINE/ERROR = 12.
        assertEquals(12, EmptyScene.entries.size)
        for (scene in listOf(EmptyScene.CONTACTS, EmptyScene.COLLECTIBLES,
            EmptyScene.ALERTS, EmptyScene.ASSETS,
            EmptyScene.BALANCE, EmptyScene.OFFLINE, EmptyScene.ERROR)) {
            assertTrue(scene in EmptyScene.entries)
        }
    }
}
