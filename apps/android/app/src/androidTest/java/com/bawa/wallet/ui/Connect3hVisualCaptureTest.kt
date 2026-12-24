package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.market.PairStats
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.AccountsContent
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HouseBigTitleHeader
import com.bawa.wallet.ui.screens.HouseStateBlock
import com.bawa.wallet.ui.screens.HouseMenuDisc
import com.bawa.wallet.ui.screens.HouseQuickAction
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.AmountEntryArea
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.SendFeeLine
import com.bawa.wallet.ui.screens.SendFeeSheetContent
import com.bawa.wallet.ui.screens.TokenIcon
import com.bawa.wallet.ui.screens.SkeletonAssetRows
import com.bawa.wallet.ui.screens.SkeletonStatsGrid
import com.bawa.wallet.ui.screens.SkeletonTileGrid
import com.bawa.wallet.ui.screens.TokenMarketSection
import com.bawa.wallet.ui.screens.heroFigureStyle
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

/**
 * Connect3h visual B6: capture proof for the deferred-list
 * polish — Nord geometry (412x915dp), 320dp + large font,
 * light/dark/night. Fixtures render the real components;
 * captures land in the app external files dir and are
 * pulled to connect3h/shots/.
 */
class Connect3hVisualCaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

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
    private fun accounts() {
        AccountsContent(
            accounts = listOf(
                AccountUi(0, "Account 1", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
                AccountUi(1, "Account 2", "0x8Ba1f109551bD432803012645Ac136ddd64DBA72"),
            ),
            selectedIndex = 0,
            onSelect = {},
            onAdd = {},
            onRename = { _, _ -> },
            onBack = {},
        )
    }

    @Test
    fun captureAccountsNordLightDarkNight() {
        phone { accounts() }
        rule.onNodeWithTag("account-overflow-0").assertIsDisplayed()
        save("c3h-accounts-nord-light.png")
        rule.onNodeWithTag("account-overflow-1").performClick()
        rule.onNodeWithTag("account-rename-1").assertIsDisplayed()
        save("c3h-accounts-overflow-menu.png")
    }

    @Test
    fun captureAccountsDark() {
        phone(dark = true) { accounts() }
        save("c3h-accounts-nord-dark.png")
    }

    @Test
    fun captureAccountsNight() {
        phone(dark = true, night = true) { accounts() }
        save("c3h-accounts-nord-night.png")
    }

    private fun stats() = PairStats(
        pairAddress = "0x0000000000000000000000000000000000000000",
        chartPairAddress = "0x0000000000000000000000000000000000000000",
        dexId = "uniswap",
        priceUsd = BigDecimal("1.00"),
        changeH24 = BigDecimal("0.50"),
        changeH6 = BigDecimal("0.20"),
        changeH1 = BigDecimal("-0.10"),
        volumeH24 = BigDecimal("45600000"),
        liquidityUsd = BigDecimal("5000000"),
        marketCap = BigDecimal("1230000000"),
        fdv = BigDecimal("2500000000"),
        pairBaseSymbol = "USDC",
        pairQuoteSymbol = "WETH",
        tradesH24 = 21376,
        buysH24 = 12000,
        sellsH24 = 9376,
        pairCreatedAtMillis = System.currentTimeMillis() - 400L * 86_400_000L,
    )

    @Test
    fun captureMarketGroupedLight() {
        phone {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                TokenMarketSection(
                    stats = stats(),
                    chainName = "Ethereum",
                    fiatCurrency = FiatCurrency.USD,
                    fxRate = BigDecimal.ONE,
                )
            }
        }
        save("c3h-market-grouped-light.png")
    }

    @Test
    fun captureMarketGroupedDark() {
        phone(dark = true) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                TokenMarketSection(
                    stats = stats(),
                    chainName = "Ethereum",
                    fiatCurrency = FiatCurrency.USD,
                    fxRate = BigDecimal.ONE,
                )
            }
        }
        save("c3h-market-grouped-dark.png")
    }

    @Test
    fun captureSkeletonsLight() {
        phone {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                SkeletonAssetRows(count = 3)
                SkeletonTileGrid(count = 2)
                SkeletonStatsGrid()
            }
        }
        save("c3h-skeletons-light.png")
    }

    @Test
    fun captureSkeletonsDark() {
        phone(dark = true) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                SkeletonAssetRows(count = 3)
                SkeletonTileGrid(count = 2)
                SkeletonStatsGrid()
            }
        }
        save("c3h-skeletons-dark.png")
    }

    @Test
    fun captureHeroTotalLongNarrowLargeFont() {
        // 320dp + fontScale 1.3: the long total must step
        // down whole, never clip mid-figure.
        phone(width = 320, height = 700, fontScale = 1.3f) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg),
            ) {
                HouseBigTitleHeader(title = "Send", onBack = {})
                Spacer(Modifier.height(Spacing.xl))
                val total = "₹1,23,45,678.90"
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
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight,
                        widePill = true,
                    )
                    HouseQuickAction(
                        icon = AppIcons.SendOutline, label = "Send",
                        onClick = {}, enabled = true,
                        modifier = Modifier.weight(1f),
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight,
                        widePill = true,
                    )
                    HouseQuickAction(
                        icon = AppIcons.SwapOutline, label = "Swap",
                        onClick = {}, enabled = true,
                        modifier = Modifier.weight(1f),
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight,
                        widePill = true,
                    )
                    HouseQuickAction(
                        icon = AppIcons.MoreHorizOutline, label = "More",
                        onClick = {}, enabled = true,
                        modifier = Modifier.weight(1f),
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight,
                        widePill = true,
                    )
                }
                Spacer(Modifier.height(Spacing.xl))
                HouseRow(
                    title = "Security",
                    chevron = true,
                    leading = {
                        HouseMenuDisc(
                            icon = AppIcons.ShieldCheck,
                            discColor = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = {},
                )
            }
        }
        save("c3h-hero-long-320-largefont.png")
    }

    @Test
    fun captureSheetContentLight() {
        phone {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                SendFeeSheetContent(current = FeeTier.NORMAL, onSelect = {})
            }
        }
        save("c3h-sheet-fee-light.png")
    }

    @Composable
    private fun kitSpecies() {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.lg)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            HouseBigTitleHeader(title = "More")
            HouseRow(
                title = "Security",
                chevron = true,
                leading = {
                    HouseMenuDisc(
                        icon = AppIcons.ShieldCheck,
                        discColor = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = {},
            )
            HouseRow(
                title = "Networks",
                value = "Ethereum",
                chevron = true,
                leading = {
                    HouseMenuDisc(
                        icon = AppIcons.LinkOutline,
                        discColor = MaterialTheme.colorScheme.tertiary,
                    )
                },
                onClick = {},
            )
            HouseBanner(
                text = "Check the address before you send.",
                tone = HouseBannerTone.CAUTION,
            )
            HouseStateBlock(
                heading = "No activity yet",
                actionLabel = "Receive",
                onAction = {},
                compact = true,
            )
        }
    }

    @Test
    fun captureKitSpeciesLight() {
        phone { kitSpecies() }
        save("c3h-kit-species-light.png")
    }

    @Test
    fun captureKitSpeciesDark() {
        phone(dark = true) { kitSpecies() }
        save("c3h-kit-species-dark.png")
    }

    @Test
    fun captureAccountsSmallPhone() {
        phone(width = 360, height = 800) { accounts() }
        save("c3h-accounts-360-light.png")
    }

    @Test
    fun captureAccountsTablet() {
        phone(width = 600, height = 960) { accounts() }
        save("c3h-accounts-600-light.png")
    }

    @Test
    fun captureKitLandscape() {
        phone(width = 915, height = 412) { kitSpecies() }
        save("c3h-kit-landscape-light.png")
    }

    @Test
    fun captureAccountsFont20() {
        phone(fontScale = 2.0f) { accounts() }
        save("c3h-accounts-nord-font20.png")
    }

    @Test
    fun captureKitFont20() {
        phone(fontScale = 2.0f) { kitSpecies() }
        save("c3h-kit-font20.png")
    }

    @Test
    fun captureSendFeeBelowKeypad() {
        phone {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                HouseBigTitleHeader(title = "Send")
                AmountEntryArea(
                    state = com.bawa.wallet.ui.AmountEntryState(),
                    symbol = "ETH", fiatCurrencyCode = "USD",
                    displayText = "0.25", secondaryText = "≈ $812.40",
                    fiatAvailable = true, locked = false,
                    onDigit = {}, onDot = {}, onBackspace = {},
                    onToggle = {}, onMax = {},
                )
                SendFeeLine(FeeTier.NORMAL, "0.00042 ETH") {}
                HousePrimaryButton(label = "Review", onClick = {})
            }
        }
        rule.onNodeWithTag("send-fee-line").assertIsDisplayed()
        save("c3h-send-fee-below-keypad.png")
    }

    @Test
    fun captureTokenHeaderActions() {
        phone {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Row {
                    TokenIcon("ETH", 1L, null, iconSize = com.bawa.wallet.ui.theme.SizeTokens.TouchTarget)
                    Spacer(Modifier.size(Spacing.md))
                    Column {
                        Text("Ethereum", style = MaterialTheme.typography.titleLarge)
                        Text("ETH · 3 chains", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("$3,249.60", style = heroFigureStyle("$3,249.60"))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    HouseQuickAction(AppIcons.SendOutline, "Send", {}, true,
                        Modifier.weight(1f), tinted = true, widePill = true,
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight)
                    HouseQuickAction(AppIcons.SwapOutline, "Swap", {}, true,
                        Modifier.weight(1f), tinted = true, widePill = true,
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight)
                    HouseQuickAction(AppIcons.ReceiveOutline, "Receive", {}, true,
                        Modifier.weight(1f), tinted = true, widePill = true,
                        discSize = com.bawa.wallet.ui.theme.SizeTokens.ActionPillHeight)
                }
            }
        }
        save("c3h-token-header-actions.png")
    }

    @Test
    fun captureSheetContentNight() {
        phone(dark = true, night = true) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                SendFeeSheetContent(current = FeeTier.NORMAL, onSelect = {})
            }
        }
        save("c3h-sheet-fee-night.png")
    }

    @Test
    fun captureWave2MarketFinerCollapsedLight() {
        phone {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                TokenMarketSection(
                    stats = stats(),
                    chainName = "Ethereum",
                    fiatCurrency = FiatCurrency.USD,
                    fxRate = BigDecimal.ONE,
                )
            }
        }
        rule.onNodeWithTag("token-market-details").assertIsDisplayed()
        save("w2-market-finer-collapsed-light.png")
    }

    @Test
    fun captureWave2MarketFinerExpandedDark() {
        phone(dark = true) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                TokenMarketSection(
                    stats = stats(),
                    chainName = "Ethereum",
                    fiatCurrency = FiatCurrency.USD,
                    fxRate = BigDecimal.ONE,
                )
            }
        }
        rule.onNodeWithTag("token-market-details").performClick()
        save("w2-market-finer-expanded-dark.png")
    }

    @Test
    fun captureWave2MarketFinerNight360() {
        phone(dark = true, night = true, width = 360) {
            Column(
                modifier = Modifier.padding(horizontal = Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                TokenMarketSection(
                    stats = stats(),
                    chainName = "Ethereum",
                    fiatCurrency = FiatCurrency.USD,
                    fxRate = BigDecimal.ONE,
                )
            }
        }
        rule.onNodeWithTag("token-market-details").assertIsDisplayed()
        save("w2-market-finer-night-360.png")
    }
}
