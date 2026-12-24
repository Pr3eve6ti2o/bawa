package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ClickTour Phase C2 (20 Dec 2026): Additional features >
 * Mini features toggles (Send to many / News / Positions /
 * NFTs, defaults ON), Learn renamed News, continuous-scroll
 * News reader — policy + wiring pins per toggle/state.
 */
class ClickTourC2Test {

    private fun read(rel: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/bawa/wallet/$rel"),
            File("src/main/java/com/bawa/wallet/$rel"),
        )
        return candidates.first { it.isFile }.readText()
    }

    private fun readRes(rel: String): String {
        val candidates = listOf(
            File("app/src/main/res/$rel"),
            File("src/main/res/$rel"),
        )
        return candidates.first { it.isFile }.readText()
    }

    @Test
    fun defaultsAreAllOn() {
        val d = MiniFeaturesPolicy.DEFAULTS
        assertTrue(d.sendToMany)
        assertTrue(d.news)
        assertTrue(d.positions)
        assertTrue(d.nfts)
        assertEquals(MiniFeatures(), d)
        // Pref keys are the shipped names.
        assertEquals("mini_send_to_many", MiniFeaturesPolicy.KEY_SEND_TO_MANY)
        assertEquals("mini_news", MiniFeaturesPolicy.KEY_NEWS)
        assertEquals("mini_positions", MiniFeaturesPolicy.KEY_POSITIONS)
        assertEquals("mini_nfts", MiniFeaturesPolicy.KEY_NFTS)
        // VM seeds from prefs with the ON defaults.
        val vm = read("ui/WalletViewModel.kt")
        assertTrue(vm.contains("MiniFeaturesPolicy.DEFAULTS.sendToMany"))
        assertTrue(vm.contains("fun setMiniSendToMany"))
        assertTrue(vm.contains("fun setMiniNews"))
        assertTrue(vm.contains("fun setMiniPositions"))
        assertTrue(vm.contains("fun setMiniNfts"))
    }

    @Test
    fun eachToggleGatesOnlyItself() {
        val all = MiniFeatures()
        assertTrue(MiniFeaturesPolicy.showSendToMany(all))
        assertTrue(MiniFeaturesPolicy.showNews(all))
        assertTrue(MiniFeaturesPolicy.showPositions(all))
        assertTrue(MiniFeaturesPolicy.showNfts(all))

        val noBatch = all.copy(sendToMany = false)
        assertFalse(MiniFeaturesPolicy.showSendToMany(noBatch))
        assertTrue(MiniFeaturesPolicy.showNews(noBatch))
        assertTrue(MiniFeaturesPolicy.showPositions(noBatch))
        assertTrue(MiniFeaturesPolicy.showNfts(noBatch))

        val noNews = all.copy(news = false)
        assertFalse(MiniFeaturesPolicy.showNews(noNews))
        assertTrue(MiniFeaturesPolicy.showSendToMany(noNews))

        val noPositions = all.copy(positions = false)
        assertFalse(MiniFeaturesPolicy.showPositions(noPositions))
        assertTrue(MiniFeaturesPolicy.showNfts(noPositions))

        val noNfts = all.copy(nfts = false)
        assertFalse(MiniFeaturesPolicy.showNfts(noNfts))
        assertTrue(MiniFeaturesPolicy.showPositions(noNfts))

        val none = MiniFeatures(false, false, false, false)
        assertFalse(MiniFeaturesPolicy.showSendToMany(none))
        assertFalse(MiniFeaturesPolicy.showNews(none))
        assertFalse(MiniFeaturesPolicy.showPositions(none))
        assertFalse(MiniFeaturesPolicy.showNfts(none))
    }

    @Test
    fun searchScopesDropCollectiblesWhenNftsOff() {
        assertTrue(
            MiniFeaturesPolicy.searchScopes(true).contains("Collectibles"),
        )
        assertFalse(
            MiniFeaturesPolicy.searchScopes(false).contains("Collectibles"),
        )
        assertEquals(
            "Tokens · Activity · Contacts · Browser",
            MiniFeaturesPolicy.searchScopeLine(false),
        )
        val search = read("ui/screens/GlobalSearch.kt")
        assertTrue(search.contains("if (!nftsOn || query.isBlank())"))
        assertTrue(search.contains("searchScopeLine(nftsEnabled)"))
    }

    @Test
    fun newsReaderPagination() {
        val policy = read("ui/MiniFeaturesPolicy.kt")
        assertTrue(!policy.contains("fun newsReader")) // REDO: pagination deleted
        assertTrue(!policy.contains("NEWS_READER_PAGE"))
    }

    @Test
    fun gatingWiringEveryEntry() {
        // More: row after About + gated NFTs/Positions rows.
        val more = read("ui/screens/More.kt")
        assertTrue(more.contains("more-additional-features"))
        assertTrue(more.contains("showNfts(miniFeatures)"))
        assertTrue(more.contains("showPositions(miniFeatures)"))
        assertTrue(
            more.indexOf("more-about") < more.indexOf("more-additional-features"),
        )
        // Additional features screen: Mini features + 4 toggles only.
        val screen = read("ui/screens/AdditionalFeatures.kt")
        assertTrue(screen.contains("R.string.mini_features"))
        listOf(
            "mini-send-to-many", "mini-news",
            "mini-positions", "mini-nfts",
        ).forEach { assertTrue(it, screen.contains(it)) }
        // Send: entry + overlay gated, deep state forced closed.
        val send = read("ui/screens/Send.kt")
        assertTrue(send.contains("if (showBatch && sendToManyOn)"))
        assertTrue(send.contains("if (!sendToManyOn) showBatch = false"))
        assertTrue(send.contains("if (sendToManyOn) {"))
        // Discover: News block/screen/readers gated, no fetch off.
        val discover = read("ui/screens/Discover.kt")
        assertTrue(discover.contains("if (newsEnabled) {"))
        assertTrue(discover.contains("LearnLiveBlock("))
        assertTrue(discover.contains("if (!newsEnabled) {"))
        // Portfolio: tabs/segment/detail/market/footer gated.
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("if (nftsOn && currentSegment"))
        assertTrue(portfolio.contains("if (positionsOn) item {"))
        assertTrue(portfolio.contains("if (nftsOn) nftDetail"))
        // AppRoot: destination + deep-state forcing.
        val root = read("ui/AppRoot.kt")
        assertTrue(root.contains("Destination.AdditionalFeatures"))
        assertTrue(root.contains("showPositions && positionsOn"))
        assertTrue(root.contains("if (!positionsOn) showPositions = false"))
        assertTrue(root.contains("newsEnabled = MiniFeaturesPolicy.showNews"))
    }

    @Test
    fun learnRenamedNewsEverywhereVisible() {
        val en = readRes("values/strings.xml")
        assertTrue(en.contains("<string name=\"discover_learn\">News</string>"))
        assertFalse(Regex("""\bLearn\b""").containsMatchIn(en))
        // BH-S15: English-only catalogue.
        // Privacy recipients name News, not Learn.
        val recipients = read("ui/DataRecipientsPolicy.kt")
        assertTrue(recipients.contains("\"News articles\""))
        assertFalse(recipients.contains("\"Learn articles\""))
        // New C2 strings exist in both locales (parity guard
        // itself is LocalisationIconsSwipeTest).
        listOf(
            "more_additional_features", "mini_features", "news_up_to_date",
        ).forEach {
            assertTrue(it, en.contains("name=\"$it\""))
        }
    }

    @Test
    fun continuousReaderWiring() {
        val live = read("ui/screens/LearnLiveUi.kt")
        // List snapshot + index, LazyColumn, pagination, end card.
        assertTrue(live.contains("onOpenArticle(state.articles, index)"))
        assertTrue(live.contains("onOpenArticle(liveShown, index)"))
        assertTrue(live.contains("news-reels-pager")) // spec 23 Dec reels
        assertTrue(!live.contains("newsReaderShouldGrow")) // REDO lazy bounds
        assertTrue(live.contains("news-reader-end"))
        assertTrue(live.contains("R.string.news_up_to_date"))
        // Source/time/host stays on every card.
        assertTrue(live.contains("learn_reader_source_time_host"))
        // Bundled guides: continuous, no Next button.
        val discover = read("ui/screens/Discover.kt")
        assertTrue(discover.contains("news-guides-list"))
        assertFalse(discover.contains("learn-next"))
        assertFalse(discover.contains("discover_next_article"))
    }

    @Test
    fun batchSendSurfaceIntact() {
        // Send-to-many ON keeps the full shipped flow: the
        // toggle gates entry only, never the pipeline.
        val batch = read("ui/screens/BatchSend.kt")
        assertTrue(batch.contains("duplicate"))
        assertTrue(batch.contains("BatchPolicy"))
        val policy = read("send/BatchSend.kt")
        assertTrue(policy.contains("duplicateLegs"))
    }
}
