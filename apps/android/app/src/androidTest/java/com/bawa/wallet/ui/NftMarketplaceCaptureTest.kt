package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.nft.MarketListing
import com.bawa.wallet.nft.MarketResult
import com.bawa.wallet.nft.Marketplace
import com.bawa.wallet.nft.NftAttribute
import com.bawa.wallet.ui.screens.MarketBrowse
import com.bawa.wallet.ui.screens.MarketListingDetail
import com.bawa.wallet.ui.screens.MarketOverlay
import com.bawa.wallet.ui.screens.NftMarketplaceSection
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Connect3h NFT marketplace captures + flow: empty-gallery
 * listings grid (all three legs, chain badges, price pills,
 * filter + redirect chips), tap -> main details -> Buy
 * button emits the exact item URL with connect enabled for
 * EVM and disabled for TON. Fixture listings, no network.
 */
class NftMarketplaceCaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun listings(): List<MarketListing> = listOf(
        MarketListing(
            marketplace = Marketplace.OPENSEA, chainId = 1,
            chainName = "Ethereum", name = "Bored Ape #7",
            collectionName = "Bored Ape Yacht Club", imageUrl = null,
            priceText = "12.5 ETH",
            contract = "0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D",
            tokenId = "7",
            seller = "0x1111111111111111111111111111111111111111",
            buyUrl = "https://opensea.io/item/ethereum/" +
                "0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D/7",
            canConnectInApp = true,
            description = "A bored ape.",
            attributes = listOf(NftAttribute("Fur", "Gold")),
            altBuyUrl = "https://rarible.com/token/" +
                "0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D:7",
            altMarketplaceName = "Rarible",
        ),
        MarketListing(
            marketplace = Marketplace.MAGIC_EDEN, chainId = -2,
            chainName = "Solana", name = "Okay Bear #687",
            collectionName = "Okay Bears", imageUrl = null,
            priceText = "5.324 SOL",
            contract = "9zZG2DqMLzqx1fumuQSqk6rTWnPJ3SEZY2GSSSUzZ4iR",
            tokenId = "9zZG2DqMLzqx1fumuQSqk6rTWnPJ3SEZY2GSSSUzZ4iR",
            seller = "FRcfhfbffT6qyHwQRWAJAK2PoiEQS9AEgURtXrbYexUB",
            buyUrl = "https://magiceden.io/item-details/" +
                "9zZG2DqMLzqx1fumuQSqk6rTWnPJ3SEZY2GSSSUzZ4iR",
            canConnectInApp = false,
        ),
        MarketListing(
            marketplace = Marketplace.GETGEMS, chainId = -17,
            chainName = "TON", name = "Homemade Cake #27177",
            collectionName = null, imageUrl = null,
            priceText = "2.5 TON",
            contract = "EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c",
            tokenId = "0:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            seller = null,
            buyUrl = "https://getgems.io/nft/" +
                "EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c",
            canConnectInApp = false,
        ),
        MarketListing(
            marketplace = Marketplace.OPENSEA, chainId = 1,
            chainName = "Ethereum", name = "Azuki #42",
            collectionName = "Azuki", imageUrl = null,
            priceText = "3.25 ETH",
            contract = "0xED5AF388653567Af2F388E6224dC7C4b3241C544",
            tokenId = "42", seller = null,
            buyUrl = "https://opensea.io/item/ethereum/" +
                "0xED5AF388653567Af2F388E6224dC7C4b3241C544/42",
            canConnectInApp = true,
        ),
    )

    private fun phone(
        dark: Boolean = false,
        night: Boolean = false,
        width: Int = 412,
        height: Int = 915,
        fontScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f, fontScale),
            ) {
                BawaWalletTheme(darkTheme = dark, nightTheme = night) {
                    Surface(modifier = Modifier.size(width.dp, height.dp)) {
                        content()
                    }
                }
            }
        }
    }

    @Composable
    private fun section() {
        // Host exactly as CollectiblesSegmentContent does:
        // overlay above the scroll column.
        var selected by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<MarketListing?>(null)
        }
        var browsing by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<MarketBrowse?>(null)
        }
        if (MarketOverlay(
                selected = selected,
                browsing = browsing,
                onBackFromDetail = { selected = null },
                onOpenBrowse = { browsing = it },
                onCloseBrowse = { browsing = null },
            )
        ) {
            return
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            NftMarketplaceSection(
                query = "",
                loader = { MarketResult(emptyList(), emptySet()) },
                onOpenListing = { selected = it },
                onOpenBrowse = { browsing = it },
                initialResult = MarketResult(listings(), emptySet()),
            )
        }
    }

    @Test
    fun captureMarketplaceLight() {
        phone { section() }
        rule.onNodeWithText("Listed for sale").assertIsDisplayed()
        rule.onNodeWithText("12.5 ETH").assertIsDisplayed()
        rule.onNodeWithText("5.324 SOL").assertIsDisplayed()
        save("nft-market-light.png")
    }

    @Test
    fun captureMarketplaceDark() {
        phone(dark = true) { section() }
        save("nft-market-dark.png")
    }

    @Test
    fun captureMarketplaceNightFont() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            section()
        }
        save("nft-market-night-font13.png")
    }

    @Test
    fun tapListingOpensDetailWithBuy() {
        phone { section() }
        rule.onNodeWithText("Bored Ape #7").performClick()
        rule.onNodeWithTag("nft-market-detail").assertIsDisplayed()
        rule.onNodeWithTag("nft-market-detail-price").assertIsDisplayed()
        rule.onNodeWithText("Buy on OpenSea").assertIsDisplayed()
        rule.onNodeWithText("Buy on Rarible").assertIsDisplayed()
        save("nft-market-detail.png")
    }

    @Test
    fun detailBuyEmitsExactUrlAndConnectFlag() {
        var opened: Triple<String, String, Boolean>? = null
        val listing = listings().first()
        phone {
            MarketListingDetail(
                listing = listing,
                onBack = {},
                onOpen = { title, url, connect ->
                    opened = Triple(title, url, connect)
                },
            )
        }
        rule.onNodeWithTag("nft-market-buy").performClick()
        assertEquals(
            Triple("OpenSea", listing.buyUrl, true), opened,
        )
    }

    @Test
    fun tonDetailIsViewOnlyWithHonestLine() {
        var opened: Triple<String, String, Boolean>? = null
        val listing = listings()[2]
        phone {
            MarketListingDetail(
                listing = listing,
                onBack = {},
                onOpen = { title, url, connect ->
                    opened = Triple(title, url, connect)
                },
            )
        }
        rule.onNodeWithText("View on Getgems").assertIsDisplayed()
        rule.onNodeWithText(
            "This wallet can't connect on TON yet.",
        ).assertIsDisplayed()
        rule.onNodeWithTag("nft-market-buy").performClick()
        assertEquals(Triple("Getgems", listing.buyUrl, false), opened)
        save("nft-market-detail-ton.png")
    }
}
