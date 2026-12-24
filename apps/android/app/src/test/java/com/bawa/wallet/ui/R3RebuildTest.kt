package com.bawa.wallet.ui

import com.bawa.wallet.ui.screens.EmptyScene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3 rebuild batch (Portfolio / Activity / Collectibles /
 * Positions / Approvals / Search + empty-state art):
 * partial-vs-empty honesty, settlement language,
 * position framing from read data only, approval gloss,
 * search idle scopes/states, art-set completeness
 * (gaps #3/#4/#6/#12).
 */
class R3RebuildTest {

    // ---- Activity ----

    @Test
    fun emptyFeedOverFailedChainIsPartialNotEmpty() {
        assertEquals(
            SectionStatesPolicy.ActivityEmpty.PARTIAL,
            SectionStatesPolicy.activityEmpty(anyLoaded = true, hasFailureNotice = true),
        )
    }

    @Test
    fun cleanEmptyFeedIsEmpty() {
        assertEquals(
            SectionStatesPolicy.ActivityEmpty.EMPTY,
            SectionStatesPolicy.activityEmpty(anyLoaded = true, hasFailureNotice = false),
        )
    }

    @Test
    fun unloadedFeedIsLoading() {
        assertEquals(
            SectionStatesPolicy.ActivityEmpty.LOADING,
            SectionStatesPolicy.activityEmpty(anyLoaded = false, hasFailureNotice = false),
        )
        assertEquals(
            SectionStatesPolicy.ActivityEmpty.LOADING,
            SectionStatesPolicy.activityEmpty(anyLoaded = false, hasFailureNotice = true),
        )
    }

    @Test
    fun settlementWords() {
        assertEquals("Settling", SectionStatesPolicy.settlementWord(true, false))
        assertEquals("Failed", SectionStatesPolicy.settlementWord(false, false))
        assertNull(SectionStatesPolicy.settlementWord(false, true))
    }

    @Test
    fun unknownTokenAmountDoesNotRepeatTheName() {
        assertEquals(
            "+5178",
            SectionStatesPolicy.activityAmount("+", "5178", "Unknown token"),
        )
        assertEquals(
            "−0.5 ETH",
            SectionStatesPolicy.activityAmount("−", "0.5", "ETH"),
        )
    }

    // ---- Collectibles ----

    @Test
    fun collectiblesSummaryCountsOnly() {
        assertEquals(
            "3 collectibles · 2 collections",
            SectionStatesPolicy.collectiblesSummary(3, 2),
        )
        assertEquals(
            "1 collectible · 1 collection",
            SectionStatesPolicy.collectiblesSummary(1, 1),
        )
    }

    @Test
    fun copiesLineOnlyWhenStatedAboveOne() {
        assertEquals("5 copies", SectionStatesPolicy.copiesLine("5"))
        assertNull(SectionStatesPolicy.copiesLine("1"))
        assertNull(SectionStatesPolicy.copiesLine(null))
        assertNull(SectionStatesPolicy.copiesLine("many"))
    }

    // ---- Approvals ----

    @Test
    fun approvalGlossNamesTheConsequence() {
        assertEquals(
            "Can move all your USDC, any time",
            SectionStatesPolicy.approvalGloss(true, false, "USDC", "Punks"),
        )
        assertEquals(
            "Can move all your Punks, any time",
            SectionStatesPolicy.approvalGloss(false, true, "USDC", "Punks"),
        )
        assertEquals(
            "Can move your USDC",
            SectionStatesPolicy.approvalGloss(false, false, "USDC", "Punks"),
        )
    }

    @Test
    fun unboundedApprovalsAreFlagged() {
        assertTrue(SectionStatesPolicy.approvalIsUnbounded(true, false))
        assertTrue(SectionStatesPolicy.approvalIsUnbounded(false, true))
        assertTrue(!SectionStatesPolicy.approvalIsUnbounded(false, false))
    }

    // ---- Search ----

    @Test
    fun searchScopesNameRealResultGroups() {
        assertEquals(
            "Tokens · Activity · Contacts · Collectibles · Browser",
            SectionStatesPolicy.searchScopeLine(),
        )
        // R5 crash guard: one tx = several history entries;
        // search activity hits must dedupe by chain+hash or
        // the LazyColumn key collision crashes composition.
        val src = listOf(
            java.io.File("src/main/java/com/bawa/wallet/ui/screens/GlobalSearch.kt"),
            java.io.File("app/src/main/java/com/bawa/wallet/ui/screens/GlobalSearch.kt"),
        ).first { it.isFile }.readText()
        assertTrue(src.contains(".distinctBy { it.item.chainId to it.item.hash }"))
    }

    @Test
    fun searchIdleStatesAreDistinct() {
        assertEquals(
            SectionStatesPolicy.SearchIdle.CONTENT,
            SectionStatesPolicy.searchIdle(true, trendingFailed = true, trendingFetched = false),
        )
        assertEquals(
            SectionStatesPolicy.SearchIdle.OFFLINE,
            SectionStatesPolicy.searchIdle(false, trendingFailed = true, trendingFetched = false),
        )
        assertEquals(
            SectionStatesPolicy.SearchIdle.EMPTY,
            SectionStatesPolicy.searchIdle(false, trendingFailed = false, trendingFetched = true),
        )
        assertEquals(
            SectionStatesPolicy.SearchIdle.CONTENT,
            SectionStatesPolicy.searchIdle(false, trendingFailed = false, trendingFetched = false),
        )
    }

    // ---- Empty-state art set (gap #6) ----

    @Test
    fun artSetCoversEveryR3Context() {
        val scenes = EmptyScene.entries.toSet()
        listOf(
            EmptyScene.BALANCE, EmptyScene.ACTIVITY,
            EmptyScene.COLLECTIBLES, EmptyScene.SEARCH,
            EmptyScene.OFFLINE, EmptyScene.ERROR,
        ).forEach { assertTrue("$it in set", it in scenes) }
        assertEquals(12, scenes.size)
    }

    // ---- Copy lint over R3 lines ----

    @Test
    fun r3LinesAreCopyClean() {
        val lines = listOf(
            "Couldn't load everything",
            "Couldn't load collectibles",
            "Couldn't check positions",
            "Popular didn't load",
            "Nothing popular right now",
            "Market search didn't answer",
            "All clear",
            "Settling",
            SectionStatesPolicy.searchScopeLine(),
            SectionStatesPolicy.collectiblesSummary(3, 2),
            SectionStatesPolicy.approvalGloss(true, false, "USDC", "Punks"),
        )
        lines.forEach { assertTrue(it, CopyLintPolicy.isClean(it)) }
    }
}
