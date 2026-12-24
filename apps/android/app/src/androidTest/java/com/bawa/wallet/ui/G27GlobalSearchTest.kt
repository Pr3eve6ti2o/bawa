package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.history.Direction
import com.bawa.wallet.history.FeedEntry
import com.bawa.wallet.history.HistoryItem
import com.bawa.wallet.market.MarketTokenCandidate
import com.bawa.wallet.market.TrendingPool
import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.tokens.TokenRegistry
import com.bawa.wallet.ui.screens.GlobalSearchContent
import com.bawa.wallet.ui.screens.TokenHit
import com.bawa.wallet.ui.screens.TrendingHit
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.discover.DiscoverCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.BigInteger

/**
 * G27: global search renders. The landing shows recents +
 * trending pools (labelled as pool activity); typed results
 * render the sections in the audit's order with S1 masking
 * intact; an exact paste shows the candidate card and never
 * adds anything on its own; a market failure is not dressed
 * up as "no results". The query/grouping/dedupe decisions
 * themselves are pinned on the JVM (GlobalSearchPolicyTest,
 * MarketServiceTest) — this class pins the rendering and the
 * callbacks.
 */
class G27GlobalSearchTest {

    @get:Rule
    val rule = createComposeRule()

    private val usdcBase = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
    private val usdcKey = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"

    private fun save(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[roots.fetchSemanticsNodes().size - 1]
            .captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun usdcHit(): TokenHit {
        val info = TokenRegistry.find(8453, usdcBase)!!
        val row = AssetRow(
            chain = Chain.BASE,
            token = info,
            symbol = "USDC",
            name = "USD Coin",
            contract = usdcBase,
            rawBalance = BigInteger("250000000"),
            decimals = 6,
            usdPrice = BigDecimal.ONE,
            usdValue = BigDecimal("250"),
        )
        return TokenHit(
            GlobalSearchPolicy.LocalTokenRecord(
                key = usdcKey,
                chainId = 8453,
                contract = usdcBase.lowercase(),
                symbol = "USDC",
                name = "USD Coin",
                held = true,
                registryVerified = true,
            ),
            row,
        )
    }

    private fun wethCandidate() = MarketTokenCandidate(
        chainId = 8453,
        contract = "0x4200000000000000000000000000000000000006",
        symbol = "WETH",
        name = "Wrapped Ether",
        priceUsd = BigDecimal("3700.50"),
        changeH24 = BigDecimal("1.85"),
        liquidityUsd = BigDecimal("8000000"),
    )

    private fun activityEntry() = FeedEntry(
        item = HistoryItem(
            chainId = 8453,
            hash = "0xfeedface00000000000000000000000000000000000000000000000000000000",
            timestampMillis = 1796000000000,
            direction = Direction.IN,
            counterparty = "0x1111111111111111111111111111111111111111",
            valueRaw = "250000000",
            feeWei = null,
            status = "ok",
            method = null,
            isTokenTransfer = true,
            tokenContract = usdcBase,
            tokenSymbol = "USDC",
            tokenDecimals = 6,
            pending = false,
        ),
        chain = Chain.BASE,
        fiatUsd = null,
    )

    private fun nftItem() = NftItem(
        chainId = 1,
        contract = "0xbc4ca0eda7647a8ab7c2061c2e118a18a936f13d",
        tokenId = "42",
        name = "Ape #42",
        imageUrl = null,
        collectionName = "Bored Ape Yacht Club",
        collectionSymbol = "BAYC",
        tokenType = "ERC-721",
        description = null,
        attributes = emptyList(),
    )

    private class Callbacks {
        var openedAsset: AssetRow? = null
        var openedMarket: MarketTokenCandidate? = null
        var pasteAdd: String? = null
        var openedActivity: Pair<Long, String>? = null
        var removedRecent: String? = null
        var clearedRecents = false
        var addToken = false
        var clearedQuery = false
        var action: GlobalSearchPolicy.SearchAction? = null
    }

    private fun host(
        query: String = "",
        recents: List<TokenHit> = emptyList(),
        trendingHits: List<TrendingHit> = emptyList(),
        trendingFetchedAt: Long? = null,
        trendingFailed: Boolean = false,
        pasteAddress: String? = null,
        pasteRegistryHits: List<TokenHit> = emptyList(),
        yourTokens: List<TokenHit> = emptyList(),
        marketState: WalletViewModel.MarketSearchState =
            WalletViewModel.MarketSearchState.Idle,
        marketCandidates: List<MarketTokenCandidate> = emptyList(),
        activity: List<FeedEntry> = emptyList(),
        contacts: List<GlobalSearchPolicy.ContactRecord> = emptyList(),
        collectibles: List<Pair<Chain, NftItem>> = emptyList(),
        dapps: List<com.bawa.wallet.discover.DappEntry> = emptyList(),
        actions: List<GlobalSearchPolicy.SearchAction> = emptyList(),
        hideBalances: Boolean = false,
        cb: Callbacks = Callbacks(),
    ): Callbacks {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 800.dp)) {
                    GlobalSearchContent(
                        query = query,
                        onQueryChange = {},
                        recents = recents,
                        trendingHits = trendingHits,
                        trendingFetchedAt = trendingFetchedAt,
                        trendingFailed = trendingFailed,
                        pasteAddress = pasteAddress,
                        pasteRegistryHits = pasteRegistryHits,
                        yourTokens = yourTokens,
                        marketState = marketState,
                        marketCandidates = marketCandidates,
                        activity = activity,
                        contacts = contacts,
                        collectibles = collectibles,
                        dapps = dapps,
                        actions = actions,
                        hideBalances = hideBalances,
                        fiatCurrency = FiatCurrency.USD,
                        fxRate = BigDecimal.ONE,
                        onBack = {},
                        onOpenAsset = { cb.openedAsset = it },
                        onOpenMarketCandidate = { cb.openedMarket = it },
                        onPasteAddToken = { cb.pasteAdd = it },
                        onOpenActivity = { c, h -> cb.openedActivity = c to h },
                        onOpenContactRecord = {},
                        onOpenCollectible = { _, _ -> },
                        onOpenDapp = {},
                        onAction = { cb.action = it },
                        onOpenTrending = {},
                        onRemoveRecent = { cb.removedRecent = it },
                        onClearRecents = { cb.clearedRecents = true },
                        onAddToken = { cb.addToken = true },
                        onClearQuery = { cb.clearedQuery = true },
                    )
                }
            }
        }
        return cb
    }

    @Test
    fun landingShowsRecentsAndLabelledTrendingPools() {
        val hit = usdcHit()
        val pool = TrendingPool(
            chainId = 8453,
            poolName = "USDC / WETH",
            baseContract = usdcBase.lowercase(),
            baseSymbol = "USDC",
            baseName = "USD Coin",
            priceUsd = BigDecimal("0.9998"),
        )
        val cb = host(
            recents = listOf(hit),
            trendingHits = listOf(TrendingHit(pool, hit)),
            trendingFetchedAt = 1796000000000,
        )
        rule.onNodeWithText("Recent tokens", ignoreCase = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Popular now", ignoreCase = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Not a recommendation.", substring = true)
            .performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("global-search-trending-8453-${usdcBase.lowercase()}")
            .assertIsDisplayed()
        // Per-item removal is wired to the store callback.
        rule.onNodeWithTag("global-search-recent-remove-$usdcKey").performClick()
        assertEquals(usdcKey, cb.removedRecent)
        save("g27-landing.png")
    }

    @Test
    fun typedResultsRenderSectionsInAuditOrder() {
        val cb = host(
            query = "usdc",
            yourTokens = listOf(usdcHit()),
            marketState = WalletViewModel.MarketSearchState.Results(
                "usdc", listOf(wethCandidate()),
            ),
            marketCandidates = listOf(wethCandidate()),
            activity = listOf(activityEntry()),
        )
        rule.onNodeWithTag("global-search-token-$usdcKey").assertIsDisplayed()
        rule.onNodeWithText("250 USDC").assertIsDisplayed()
        rule.onNodeWithTag(
            "global-search-market-8453:0x4200000000000000000000000000000000000006",
        ).assertIsDisplayed()
        // The audit's order: Your tokens above Market matches.
        val yours = rule.onNodeWithText("Your tokens", ignoreCase = true)
            .fetchSemanticsNode().boundsInWindow.top
        val market = rule.onNodeWithText("Market matches", ignoreCase = true)
            .fetchSemanticsNode().boundsInWindow.top
        assertTrue("Your tokens ($yours) above Market matches ($market)", yours < market)
        // An activity hit carries its chain + hash identity.
        rule.onNodeWithTag(
            "global-search-activity-8453-" +
                "0xfeedface00000000000000000000000000000000000000000000000000000000",
        ).performClick()
        assertEquals(8453L to activityEntry().item.hash, cb.openedActivity)
        save("g27-results.png")
    }

    @Test
    fun heldBalancesMaskUnderS1() {
        host(query = "usdc", yourTokens = listOf(usdcHit()), hideBalances = true)
        rule.onNodeWithText("••••").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithText("250 USDC").fetchSemanticsNodes().size,
        )
    }

    @Test
    fun exactPasteShowsTheCandidateAndNeverAutoAdds() {
        val cb = host(
            query = usdcBase,
            pasteAddress = usdcBase.lowercase(),
            pasteRegistryHits = listOf(usdcHit()),
        )
        rule.onNodeWithTag("global-search-paste-candidate").assertIsDisplayed()
        rule.onNodeWithText("In the verified registry:", substring = true)
            .assertIsDisplayed()
        // Nothing was added or handed off by the paste itself.
        assertNull(cb.pasteAdd)
        assertNull(cb.openedAsset)
        save("g27-paste.png")
    }

    @Test
    fun unknownPasteHandsOffToAddTokenOnlyOnTap() {
        val unknown = "0x9999999999999999999999999999999999999999"
        val cb = host(query = unknown, pasteAddress = unknown, pasteRegistryHits = emptyList())
        rule.onNodeWithTag("global-search-paste-candidate").assertIsDisplayed()
        rule.onNodeWithText("Not recognised", substring = true)
            .performScrollTo().assertIsDisplayed()
        assertNull(cb.pasteAdd)
        rule.onNodeWithTag("global-search-paste-add").performClick()
        assertEquals(unknown, cb.pasteAdd)
    }

    @Test
    fun noResultsStateOffersClearAndTheAddTokenHandoff() {
        val cb = host(
            query = "zzzz",
            marketState = WalletViewModel.MarketSearchState.Results(
                "zzzz", emptyList(),
            ),
        )
        rule.onNodeWithTag("global-search-no-results").assertIsDisplayed()
        rule.onNodeWithTag("global-search-add-token").performClick()
        assertTrue(cb.addToken)
    }

    @Test
    fun marketFailureIsNotDressedUpAsNoResults() {
        host(
            query = "pepe",
            marketState = WalletViewModel.MarketSearchState.Failed("pepe"),
        )
        rule.onNodeWithTag("global-search-market-failed").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithTag("global-search-no-results")
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun contactsCollectiblesDappsAndActionsRender() {
        val cb = host(
            query = "a",
            contacts = listOf(
                GlobalSearchPolicy.ContactRecord(
                    "Alice",
                    "0x1111111111111111111111111111111111111111",
                    isAccount = false,
                    accountIndex = null,
                ),
            ),
            collectibles = listOf(Chain.ETHEREUM to nftItem()),
            dapps = listOf(DiscoverCatalog.ENTRIES.first()),
            actions = GlobalSearchPolicy.searchActions("add"),
        )
        rule.onNodeWithTag(
            "global-search-contact-0x1111111111111111111111111111111111111111",
        ).assertIsDisplayed()
        rule.onNodeWithTag(
            "global-search-collectible-1-" +
                "0xbc4ca0eda7647a8ab7c2061c2e118a18a936f13d-42",
        ).assertIsDisplayed()
        rule.onNodeWithTag("global-search-dapp-uniswap").assertIsDisplayed()
        rule.onNodeWithTag("global-search-action-add-token").performClick()
        assertEquals("add-token", cb.action?.id)
    }
}
