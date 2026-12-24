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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.discover.LiveArticle
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.screens.BundledArticleRow
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HouseSectionLabel
import com.bawa.wallet.ui.screens.LiveArticleRow
import com.bawa.wallet.ui.screens.ReceiveContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test

/**
 * Wave4 visual captures (mega 18h): About / Learn rows /
 * Receive across 320/Nord-412/600, font 1.0–2.0,
 * light/dark/night. Fixtures only, no network, homepage
 * anatomy untouched.
 */
class Wave4CaptureTest {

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
    private fun learnRows() {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            HouseSectionLabel("News")
            Spacer(Modifier.height(Spacing.sm))
            HouseGroupCard {
                LiveArticleRow(
                    article = LiveArticle(
                        id = "w4-1",
                        title = "Ethereum upgrade ships " +
                            "with lower fees for everyone",
                        summary = "Summary",
                        source = "The Defiant",
                        host = "thedefiant.io",
                        url = "https://thedefiant.io/x",
                        imageUrl = null,
                        publishedAtMillis =
                            System.currentTimeMillis() - 3_600_000,
                        category = "News",
                    ),
                    showDivider = true,
                    onClick = {},
                )
                BundledArticleRow(
                    title = "Keep your recovery phrase safe",
                    meta = "Security · 3 min",
                    testTag = "wave4-guide",
                    showDivider = false,
                    onClick = {},
                )
            }
        }
    }

    @Test
    fun aboutNordLight() {
        phone { AboutScreen({}, {}, {}) }
        rule.onNodeWithText("About").assertIsDisplayed()
        save("wave4-about-nord-light.png")
    }

    @Test
    fun aboutDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            AboutScreen({}, {}, {})
        }
        save("wave4-about-dark-320-font13.png")
    }

    @Test
    fun aboutNight600() {
        phone(dark = true, night = true, width = 600, height = 960) {
            AboutScreen({}, {}, {})
        }
        save("wave4-about-night-600.png")
    }

    @Test
    fun learnRowsNordLight() {
        phone { learnRows() }
        rule.onNodeWithText(
            "Keep your recovery phrase safe",
        ).assertIsDisplayed()
        save("wave4-learn-rows-nord-light.png")
    }

    @Test
    fun learnRowsLight320Font20() {
        phone(width = 320, height = 700, fontScale = 2f) {
            learnRows()
        }
        save("wave4-learn-rows-light-320-font20.png")
    }

    @Test
    fun learnRowsNight360Font13() {
        phone(
            dark = true, night = true,
            width = 360, fontScale = 1.3f,
        ) { learnRows() }
        save("wave4-learn-rows-night-360-font13.png")
    }

    @Test
    fun receiveNordLight() {
        phone {
            var chain by remember {
                mutableStateOf(Chain.ETHEREUM)
            }
            ReceiveContent(
                address =
                    "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                chain = chain,
                onChainChange = { chain = it },
                symbol = chain.nativeSymbol,
                decimals = 18,
                tokenContract = null,
                preselected = false,
                onBack = {},
            )
        }
        save("wave4-receive-nord-light.png")
    }

    @Test
    fun receiveDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            var chain by remember {
                mutableStateOf(Chain.ETHEREUM)
            }
            ReceiveContent(
                address =
                    "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                chain = chain,
                onChainChange = { chain = it },
                symbol = chain.nativeSymbol,
                decimals = 18,
                tokenContract = null,
                preselected = false,
                onBack = {},
            )
        }
        save("wave4-receive-dark-320-font13.png")
    }
}
