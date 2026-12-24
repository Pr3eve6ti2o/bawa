package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.discover.LiveArticle
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.screens.BundledArticleRow
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSelectorRow
import com.bawa.wallet.ui.screens.ImpactCeilingRow
import com.bawa.wallet.ui.screens.LicenceDetailSheetContent
import com.bawa.wallet.ui.screens.LiveArticleRow
import com.bawa.wallet.ui.screens.SimulationCard
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.screens.SwapQuoteFreshnessPill
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave14 visual captures (mega 18h): HouseRow stacked
 * value + simulation long symbol (wave13 leftovers),
 * About subtitles, Learn provenance, licence note,
 * impact-ceiling safety copy, swap freshness — Nord
 * light, dark 320dp font1.3/2.0, night 360dp,
 * landscape, 600dp font2.0. Fixtures only, homepage
 * untouched.
 */
class Wave14CaptureTest {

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
    private fun rowsAndSim() {
        padded {
            HouseGroupCard {
                HouseRow(
                    title = "A Very Long Account Name Here",
                    subtitle = "Ethereum",
                    value = "1,234,567.89 USD",
                    chevron = true,
                    showDivider = true,
                    onClick = {},
                )
                HouseRow(
                    title = "Watch-only account",
                    value = "0.00042 ETH",
                    chevron = true,
                    onClick = {},
                )
            }
            Spacer(Modifier.height(Spacing.lg))
            HouseSelectorRow(
                title = "Asset",
                value = "VERYLONGMEMECOIN",
                subtitle = "Ethereum mainnet",
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.lg))
            SimulationCard(
                SimulationState.Available(
                    gasEstimate = BigInteger.valueOf(21000),
                    changes = listOf(
                        "-1,234.56789 ETH",
                        "+12,345,678.90 VERYLONGMEMECOIN",
                    ),
                ),
            )
        }
    }

    @Test
    fun rowsNordLight() {
        phone { rowsAndSim() }
        save("wave14-rows-nord-light.png")
    }

    @Test
    fun rowsDark320Font20() {
        phone(dark = true, width = 320, height = 1100, fontScale = 2f) {
            rowsAndSim()
        }
        save("wave14-rows-dark-320-font20.png")
    }

    @Test
    fun rowsNight360Font13() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            rowsAndSim()
        }
        save("wave14-rows-night-360-font13.png")
    }

    @Test
    fun aboutNordLight() {
        phone {
            AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
        }
        save("wave14-about-nord-light.png")
    }

    @Test
    fun aboutDark320Font13() {
        phone(dark = true, width = 320, height = 1000, fontScale = 1.3f) {
            AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
        }
        save("wave14-about-dark-320-font13.png")
    }

    @Composable
    private fun learn() {
        padded {
            HouseGroupCard {
                LiveArticleRow(
                    article = LiveArticle(
                        id = "1",
                        title = "A very long headline about " +
                            "markets and wallets today",
                        summary = "Summary",
                        source = "CoinDesk",
                        host = "coindesk.com",
                        url = "https://coindesk.com/x",
                        imageUrl = null,
                        publishedAtMillis =
                            System.currentTimeMillis() - 3600_000,
                        category = "Markets",
                    ),
                    showDivider = true,
                    onClick = {},
                )
                BundledArticleRow(
                    title = "Keeping your recovery phrase safe",
                    meta = "Security · 4 min read",
                    testTag = "wave14-guide",
                    showDivider = false,
                    onClick = {},
                )
            }
            Spacer(Modifier.height(Spacing.lg))
            SwapQuoteFreshnessPill("Quote updated 12s ago")
            Spacer(Modifier.height(Spacing.lg))
            ImpactCeilingRow(selected = 5, onSelect = {})
        }
    }

    @Test
    fun learnNordLight() {
        phone { learn() }
        save("wave14-learn-nord-light.png")
    }

    @Test
    fun learnDark320Font20() {
        phone(dark = true, width = 320, height = 1100, fontScale = 2f) {
            learn()
        }
        save("wave14-learn-dark-320-font20.png")
    }

    @Test
    fun licenceNight600Font20() {
        phone(
            dark = true, night = true, width = 600,
            height = 1000, fontScale = 2f,
        ) {
            // Sheet content scrolls itself; no outer scroll.
            Column(Modifier.fillMaxSize().padding(Spacing.lg)) {
                LicenceDetailSheetContent(
                    entry = LicencesPolicy.ENTRIES[0],
                    text = "MIT License\n\nPermission is " +
                        "hereby granted, free of charge.",
                )
            }
        }
        save("wave14-licence-night-600-font20.png")
    }

    @Test
    fun rowsLandscapeNight() {
        phone(dark = true, night = true, width = 800, height = 420) {
            rowsAndSim()
        }
        save("wave14-rows-landscape-night.png")
    }
}
