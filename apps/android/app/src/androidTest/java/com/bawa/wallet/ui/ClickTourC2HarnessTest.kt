package com.bawa.wallet.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.WalletApplication
import com.bawa.wallet.discover.LiveArticle
import com.bawa.wallet.ui.screens.AdditionalFeaturesScreen
import com.bawa.wallet.ui.screens.LiveArticleReader
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * ClickTour Phase C2 harness: Mini features toggles flip the
 * real VM flow both ways (restored ON after), and the News
 * reader scrolls continuously from the opened article
 * through the next ones to the up-to-date end card.
 */
class ClickTourC2HarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private fun vm(): WalletViewModel = WalletViewModel(
        InstrumentationRegistry.getInstrumentation().targetContext
            .applicationContext as WalletApplication,
    )

    @Test
    fun miniFeatureTogglesFlipBothWays() {
        val vm = vm()
        // Start from the shipped defaults whatever a previous
        // run left behind; restore them at the end.
        vm.setMiniSendToMany(true)
        vm.setMiniNews(true)
        vm.setMiniPositions(true)
        vm.setMiniNfts(true)
        try {
            rule.setContent {
                BawaWalletTheme {
                    Surface(Modifier.size(360.dp, 800.dp)) {
                        AdditionalFeaturesScreen(vm = vm, onBack = {})
                    }
                }
            }
            rule.onNodeWithText("Additional features").assertIsDisplayed()
            rule.onNodeWithText("Mini features").assertIsDisplayed()
            rule.onNodeWithText("Send to many").assertIsDisplayed()
            rule.onNodeWithText("News").assertIsDisplayed()
            rule.onNodeWithText("Positions").assertIsDisplayed()
            rule.onNodeWithText("NFTs").assertIsDisplayed()
            for (tag in listOf(
                "mini-send-to-many", "mini-news",
                "mini-positions", "mini-nfts",
            )) {
                rule.onNodeWithTag(tag).assertIsOn()
            }
            // Each switch off flips only its own flag.
            rule.onNodeWithTag("mini-send-to-many").performClick()
            rule.onNodeWithTag("mini-send-to-many").assertIsOff()
            assertFalse(vm.miniFeatures.value.sendToMany)
            assertTrue(vm.miniFeatures.value.news)

            rule.onNodeWithTag("mini-news").performClick()
            rule.onNodeWithTag("mini-news").assertIsOff()
            assertFalse(vm.miniFeatures.value.news)
            assertTrue(vm.miniFeatures.value.positions)

            rule.onNodeWithTag("mini-positions").performClick()
            rule.onNodeWithTag("mini-positions").assertIsOff()
            assertFalse(vm.miniFeatures.value.positions)
            assertTrue(vm.miniFeatures.value.nfts)

            rule.onNodeWithTag("mini-nfts").performClick()
            rule.onNodeWithTag("mini-nfts").assertIsOff()
            assertEquals(
                MiniFeatures(false, false, false, false),
                vm.miniFeatures.value,
            )
            // And back on again, one by one.
            for (tag in listOf(
                "mini-send-to-many", "mini-news",
                "mini-positions", "mini-nfts",
            )) {
                rule.onNodeWithTag(tag).performClick()
                rule.onNodeWithTag(tag).assertIsOn()
            }
            assertEquals(MiniFeatures(), vm.miniFeatures.value)
        } finally {
            vm.setMiniSendToMany(true)
            vm.setMiniNews(true)
            vm.setMiniPositions(true)
            vm.setMiniNfts(true)
        }
    }

    private fun article(index: Int) = LiveArticle(
        id = "c2-$index",
        title = "Headline number $index",
        summary = "Summary for article $index with enough words " +
            "to fill a card the way a real feed summary does.",
        source = "CoinDesk",
        host = "coindesk.com",
        url = "https://coindesk.com/story-$index",
        imageUrl = null,
        publishedAtMillis = System.currentTimeMillis() - 3_600_000,
        category = "News",
    )

    @Test
    fun newsReaderScrollsContinuouslyToEnd() {
        val articles = (0 until 8).map { article(it) }
        var backed = false
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 800.dp)) {
                    LiveArticleReader(
                        articles = articles,
                        startIndex = 1,
                        onBack = { backed = true },
                    )
                }
            }
        }
        // Opens on the tapped article, source/time visible.
        rule.onNodeWithText("News").assertIsDisplayed()
        rule.onNodeWithTag("learn-reader-title").assertIsDisplayed()
        rule.onNodeWithText("Headline number 1").assertIsDisplayed()
        rule.onNodeWithTag("learn-reader-source").assertIsDisplayed()
        rule.onNodeWithTag("learn-read-source").assertIsDisplayed()
        // Scrolling continues into the next articles in order,
        // growing the composed window past the first page.
        rule.onNodeWithTag("news-reader-list").performScrollToIndex(4)
        rule.onNodeWithText("Headline number 4").assertIsDisplayed()
        rule.onNodeWithTag("news-reader-list").performScrollToIndex(7)
        rule.onNodeWithText("Headline number 7").assertIsDisplayed()
        // End card, then Back to News.
        rule.onNodeWithTag("news-reader-list").performScrollToIndex(8)
        rule.onNodeWithTag("news-reader-end").assertIsDisplayed()
        rule.onNodeWithText("You're up to date").assertIsDisplayed()
        rule.onNodeWithTag("news-reader-back").performClick()
        assertTrue(backed)
    }
}
