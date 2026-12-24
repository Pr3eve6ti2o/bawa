package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.nft.MarketListing
import com.bawa.wallet.nft.MarketResult
import com.bawa.wallet.nft.Marketplace
import com.bawa.wallet.nft.NftAttribute
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.MarketBrowse
import com.bawa.wallet.ui.screens.MarketListingDetail
import com.bawa.wallet.ui.screens.MarketOverlay
import com.bawa.wallet.ui.screens.NftMarketplaceSection
import com.bawa.wallet.ui.screens.SendFeeLine
import com.bawa.wallet.ui.screens.SendFeeSheetContent
import com.bawa.wallet.ui.screens.heroFigureStyle
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave3 visual captures (mega 18h): all-phones matrix for
 * the surfaces wave3 touched — NFT marketplace tile/detail,
 * Send gas fee line + sheet with per-tier figures, home
 * 0.10.5 anatomy (hero + wide grey pills + values right).
 * 320/360/Nord-412/600/landscape, font 1.0–2.0,
 * light/dark/night. Fixtures only, no network.
 */
class Wave3CaptureTest {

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
            priceText = "0.000123 ETH",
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
    private fun marketSection() {
        var selected by remember {
            mutableStateOf<MarketListing?>(null)
        }
        var browsing by remember {
            mutableStateOf<MarketBrowse?>(null)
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
    fun nftMarketNight360Font13PriceWhole() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            marketSection()
        }
        rule.onNodeWithText("12.5 ETH").assertIsDisplayed()
        rule.onNodeWithText("5.324 SOL").assertIsDisplayed()
        save("wave3-nft-market-night-360-font13.png")
    }

    @Test
    fun nftMarketLight320Font20() {
        phone(width = 320, height = 700, fontScale = 2f) {
            marketSection()
        }
        save("wave3-nft-market-light-320-font20.png")
    }

    @Test
    fun nftMarketDark600() {
        phone(dark = true, width = 600, height = 960) {
            marketSection()
        }
        save("wave3-nft-market-dark-600.png")
    }

    @Test
    fun nftDetailNordLightDeduped() {
        phone {
            MarketListingDetail(
                listing = listings().first(),
                onBack = {},
                onOpen = { _, _, _ -> },
            )
        }
        rule.onNodeWithTag("nft-market-detail-price")
            .assertIsDisplayed()
        rule.onNodeWithText("Buy on OpenSea").assertIsDisplayed()
        save("wave3-nft-detail-nord-light.png")
    }

    @Test
    fun nftDetailDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            MarketListingDetail(
                listing = listings().first(),
                onBack = {},
                onOpen = { _, _, _ -> },
            )
        }
        save("wave3-nft-detail-dark-320-font13.png")
    }

    private val estimates = mapOf(
        FeeTier.SLOW to "~0.00031 ETH",
        FeeTier.NORMAL to "~0.00042 ETH",
        FeeTier.FAST to "~0.00058 ETH",
    )

    @Test
    fun feeSheetFiguresNordLight() {
        phone {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                SendFeeSheetContent(
                    current = FeeTier.NORMAL,
                    onSelect = {},
                    estimates = estimates,
                )
            }
        }
        rule.onNodeWithText("Selected").assertIsDisplayed()
        rule.onNodeWithText("~0.00042 ETH").assertIsDisplayed()
        save("wave3-fee-sheet-nord-light.png")
    }

    @Test
    fun feeSheetFiguresNight320Font13() {
        phone(
            dark = true, night = true,
            width = 320, height = 700, fontScale = 1.3f,
        ) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                SendFeeSheetContent(
                    current = FeeTier.FAST,
                    onSelect = {},
                    estimates = estimates,
                )
            }
        }
        save("wave3-fee-sheet-night-320-font13.png")
    }

    @Test
    fun feeSheetLandscapeDark() {
        phone(dark = true, width = 915, height = 412) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                SendFeeSheetContent(
                    current = FeeTier.SLOW,
                    onSelect = {},
                    estimates = estimates,
                )
            }
        }
        save("wave3-fee-sheet-landscape-dark.png")
    }

    @Test
    fun sendFeeLine320Font20Light() {
        phone(width = 320, height = 700, fontScale = 2f) {
            Column(modifier = Modifier.padding(Spacing.lg)) {
                SendFeeLine(
                    tier = FeeTier.NORMAL,
                    estimateText = "~0.00042 ETH",
                    onClick = {},
                )
            }
        }
        rule.onNodeWithTag("send-fee-line").assertIsDisplayed()
        save("wave3-send-fee-line-320-font20-light.png")
    }

    @Composable
    private fun homeAnatomy() {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(Spacing.xl))
            Text(
                "Account 1",
                style = MaterialTheme.typography.titleMedium,
            )
            val total = "$3.95"
            Text(
                total,
                style = heroFigureStyle(total),
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.lg))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                HouseQuickAction(
                    icon = AppIcons.AddOutline, label = "Deposit",
                    onClick = {}, enabled = true,
                    modifier = Modifier.weight(1f),
                    discSize = SizeTokens.ActionPillHeight,
                    widePill = true,
                )
                HouseQuickAction(
                    icon = AppIcons.SendOutline, label = "Send",
                    onClick = {}, enabled = true,
                    modifier = Modifier.weight(1f),
                    discSize = SizeTokens.ActionPillHeight,
                    widePill = true,
                )
                HouseQuickAction(
                    icon = AppIcons.SwapOutline, label = "Swap",
                    onClick = {}, enabled = true,
                    modifier = Modifier.weight(1f),
                    discSize = SizeTokens.ActionPillHeight,
                    widePill = true,
                )
                HouseQuickAction(
                    icon = AppIcons.MoreHorizOutline, label = "More",
                    onClick = {}, enabled = true,
                    modifier = Modifier.weight(1f),
                    discSize = SizeTokens.ActionPillHeight,
                    widePill = true,
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            HouseRow(title = "Ethereum", value = "$3.95", onClick = {})
            HouseRow(title = "Solana", value = "$0.00", onClick = {})
            HouseRow(title = "Bitcoin", value = "$0.00", onClick = {})
        }
    }

    @Test
    fun homeAnatomyNordLight() {
        phone { homeAnatomy() }
        save("wave3-home-anatomy-nord-light.png")
    }

    @Test
    fun homeAnatomy320Font13Dark() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            homeAnatomy()
        }
        save("wave3-home-anatomy-320-font13-dark.png")
    }
}
