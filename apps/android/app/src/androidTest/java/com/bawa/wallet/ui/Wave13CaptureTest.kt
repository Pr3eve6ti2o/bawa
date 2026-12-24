package com.bawa.wallet.ui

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.data.ContactAddressRecord
import com.bawa.wallet.data.ContactRecord
import com.bawa.wallet.history.ContactHistory
import com.bawa.wallet.market.Candle
import com.bawa.wallet.market.ChartPoint
import com.bawa.wallet.nft.MarketListing
import com.bawa.wallet.nft.Marketplace
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.ui.screens.AddressBlock
import com.bawa.wallet.ui.screens.CandleChart
import com.bawa.wallet.ui.screens.ChainDirectoryPicker
import com.bawa.wallet.ui.screens.ContactPageContent
import com.bawa.wallet.ui.screens.MarketListingTile
import com.bawa.wallet.ui.screens.PriceChart
import com.bawa.wallet.ui.screens.SimulationCard
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave13 visual captures (mega 18h): result hero/stepper,
 * simulation figures, address floor, chain-directory
 * disclosures, contact scope, NFT tile identity, gap +
 * candle charts at extreme prices — Nord light, dark
 * 320dp font1.3/2.0, night 360dp, landscape, 600dp.
 * Fixtures only, homepage untouched.
 */
class Wave13CaptureTest {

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
                LocalAnimatorScale provides 1f,
            ) {
                BawaWalletTheme(
                    darkTheme = dark,
                    nightTheme = night,
                ) {
                    Surface(
                        modifier = Modifier.size(width.dp, height.dp),
                    ) { content() }
                }
            }
        }
    }

    @Composable
    private fun padded(content: @Composable () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) { content() }
    }

    @Composable
    private fun result() {
        TxResultContent(
            state = TxFinalityState.PENDING,
            confirmations = 3,
            amountLabel = "Intended amount",
            amountText = "1,234,567.890123 VERYLONGMEMECOIN",
            recipientLabel = "Recipient",
            recipientText =
                "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            networkText = "Ethereum",
            feeText = "0.00042 ETH",
            txHash =
                "0x1234567890abcdef1234567890abcdef" +
                    "1234567890abcdef1234567890abcdef",
            explorerUrl = null,
            startedText = "19:31:00 UTC",
            onDone = {},
        )
    }

    @Test
    fun resultNordLight() {
        phone { result() }
        save("wave13-result-nord-light.png")
    }

    @Test
    fun resultDark320Font13() {
        phone(dark = true, width = 320, height = 900, fontScale = 1.3f) {
            result()
        }
        save("wave13-result-dark-320-font13.png")
    }

    @Composable
    private fun simAddressChain() {
        padded {
            SimulationCard(
                SimulationState.Available(
                    gasEstimate = BigInteger.valueOf(21000),
                    changes = listOf(
                        "-1,234.56789 ETH",
                        "+12,345,678.90 VERYLONGMEMECOIN",
                    ),
                ),
            )
            Spacer(Modifier.height(Spacing.lg))
            AddressBlock(
                "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            )
            Spacer(Modifier.height(Spacing.lg))
            ChainDirectoryPicker(onPick = {})
        }
    }

    @Test
    fun simNight360Font13() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            simAddressChain()
        }
        save("wave13-sim-night-360-font13.png")
    }

    @Test
    fun simDark320Font20() {
        phone(dark = true, width = 320, height = 1000, fontScale = 2f) {
            simAddressChain()
        }
        save("wave13-sim-dark-320-font20.png")
    }

    @Composable
    private fun contact() {
        ContactPageContent(
            contact = ContactRecord(
                id = 1,
                name = "A Very Long Contact Name Here",
                note = "",
                addresses = listOf(
                    ContactAddressRecord(
                        "0xF278cF59F82eDcf871d630F28EcC8056" +
                            "f25C1cdb",
                        null,
                    ),
                ),
            ),
            entries = emptyList(),
            totals = ContactHistory.Totals(2, 1, 0, 1766000000000L),
            fiatCurrency = FiatCurrency.USD,
            fxRate = BigDecimal.ONE,
            onSend = {},
            onShare = {},
            onOpenEntry = {},
            onEdit = {},
            onBack = {},
        )
    }

    @Test
    fun contactNordLight() {
        phone { contact() }
        save("wave13-contact-nord-light.png")
    }

    @Test
    fun contactDark320Font13() {
        phone(dark = true, width = 320, height = 900, fontScale = 1.3f) {
            contact()
        }
        save("wave13-contact-dark-320-font13.png")
    }

    private fun listing() = MarketListing(
        marketplace = Marketplace.MAGIC_EDEN,
        chainId = 1,
        chainName = "Ethereum",
        name = "A Very Long Listed NFT Name #12345",
        collectionName = "Long Collection",
        imageUrl = null,
        priceText = "1,234.56789 ETH",
        contract = "0x000000000000000000000000000000000000dEaD",
        tokenId = "12345",
        seller = null,
        buyUrl = "https://magiceden.io/item",
        canConnectInApp = true,
    )

    @Test
    fun nftTilesNight600Font20() {
        phone(
            dark = true, night = true, width = 600,
            height = 900, fontScale = 2f,
        ) {
            padded {
                Row(Modifier.fillMaxWidth()) {
                    MarketListingTile(
                        listing(),
                        modifier = Modifier.weight(1f),
                        onClick = {},
                    )
                    Spacer(Modifier.size(Spacing.md))
                    MarketListingTile(
                        listing(),
                        modifier = Modifier.weight(1f),
                        onClick = {},
                    )
                }
            }
        }
        save("wave13-nft-night-600-font20.png")
    }

    @Composable
    private fun charts() {
        val tiny = BigDecimal("1E-40")
        padded {
            Text(
                "Gap chart",
                style = MaterialTheme.typography.titleMedium,
            )
            PriceChart(
                points = listOf(
                    ChartPoint(0, BigDecimal("1.0")),
                    ChartPoint(900, BigDecimal("2.0")),
                    ChartPoint(1800, BigDecimal("0.5")),
                    ChartPoint(7200, BigDecimal("3.0")),
                    ChartPoint(8100, BigDecimal("2.5")),
                ),
                gapAware = true,
                bucketStepSeconds = 900,
                spanSeconds = 8100,
                selectedIndex = 3,
            )
            Spacer(Modifier.height(Spacing.lg))
            Text(
                "Candles 1e-40",
                style = MaterialTheme.typography.titleMedium,
            )
            CandleChart(
                candles = listOf(
                    Candle(
                        0, tiny,
                        tiny.multiply(BigDecimal(2)),
                        tiny.multiply(BigDecimal("0.5")),
                        tiny.multiply(BigDecimal("1.5")),
                        BigDecimal("1E+38"),
                    ),
                    Candle(
                        900,
                        tiny.multiply(BigDecimal("1.5")),
                        tiny.multiply(BigDecimal(3)),
                        tiny,
                        tiny.multiply(BigDecimal("2.5")),
                        BigDecimal("1E+40"),
                    ),
                    Candle(
                        1800,
                        tiny.multiply(BigDecimal("2.5")),
                        tiny.multiply(BigDecimal("2.6")),
                        tiny.multiply(BigDecimal("0.8")),
                        tiny,
                        BigDecimal("5E+39"),
                    ),
                ),
            )
        }
    }

    @Test
    fun chartsNordLight() {
        phone { charts() }
        save("wave13-charts-nord-light.png")
    }

    @Test
    fun chartsLandscapeNight() {
        phone(dark = true, night = true, width = 800, height = 360) {
            charts()
        }
        save("wave13-charts-landscape-night.png")
    }
}
