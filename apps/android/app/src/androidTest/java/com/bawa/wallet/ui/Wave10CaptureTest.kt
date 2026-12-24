package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.discover.LiveArticle
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.screens.AddressSheetContent
import com.bawa.wallet.ui.screens.BundledArticleRow
import com.bawa.wallet.ui.screens.HouseGroupCard
import com.bawa.wallet.ui.screens.HouseSectionLabel
import com.bawa.wallet.ui.screens.LicencesScreen
import com.bawa.wallet.ui.screens.LiveArticleRow
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.screens.XpubAddressList
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave10 visual captures (mega 18h): the wave9-live
 * defect surfaces re-shot — Learn / Licences / swipe /
 * picker / About / Xpub / address sheet across
 * 320/360/Nord-412/600/landscape, font 1.0-2.0,
 * light/dark/night. Fixtures only, homepage untouched.
 */
class Wave10CaptureTest {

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
    private fun learnRows() {
        padded {
            HouseSectionLabel("News")
            Spacer(Modifier.height(Spacing.sm))
            HouseGroupCard {
                LiveArticleRow(
                    article = LiveArticle(
                        id = "w10-1",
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
                    testTag = "wave10-guide",
                    showDivider = false,
                    onClick = {},
                )
            }
        }
    }

    @Test
    fun learnLight320Font20() {
        phone(width = 320, height = 800, fontScale = 2f) { learnRows() }
        save("wave10-learn-light-320-font20.png")
    }

    @Test
    fun learnNight360Font13() {
        phone(dark = true, night = true, width = 360, height = 800, fontScale = 1.3f) {
            learnRows()
        }
        save("wave10-learn-night-360-font13.png")
    }

    @Test
    fun licencesNight360Font20() {
        phone(dark = true, night = true, width = 360, fontScale = 2f) {
            LicencesScreen {}
        }
        save("wave10-licences-night-360-font20.png")
    }

    @Test
    fun licencesNordLight() {
        phone { LicencesScreen {} }
        save("wave10-licences-nord-light.png")
    }

    @Test
    fun swipeDark320Font20() {
        phone(dark = true, width = 320, height = 700, fontScale = 2f) {
            padded {
                SwipeToConfirm(
                    label = "Swipe to confirm",
                    armed = true, onConfirm = {},
                )
                Spacer(Modifier.height(Spacing.lg))
                SwipeToConfirm(
                    label = "Swipe to attempt cancellation",
                    armed = true, onConfirm = {},
                    testTagPrefix = "swipe-cancel",
                )
                Spacer(Modifier.height(Spacing.lg))
                SwipeToConfirm(
                    label = "Swipe to confirm",
                    armed = false, onConfirm = {},
                    testTagPrefix = "swipe-locked",
                )
            }
        }
        save("wave10-swipe-dark-320-font20.png")
    }

    @Test
    fun swipeNordLight() {
        phone {
            padded {
                SwipeToConfirm(
                    label = "Swipe to confirm",
                    armed = true, onConfirm = {},
                )
            }
        }
        save("wave10-swipe-nord-light.png")
    }

    @Composable
    private fun pickerSheet() {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(vertical = Spacing.lg)) {
                    SwapTokenPickerContent(
                        options = listOf(
                            PickerOption(
                                SwapTokenKey(1, null), "ETH",
                                "Ethereum", 18, true,
                                BigInteger("1500000000000000000"),
                                BigDecimal("4500.00"),
                            ),
                            PickerOption(
                                SwapTokenKey(
                                    1,
                                    "0xA0b86991c6218b36c1d19D4a2e9" +
                                        "Eb0cE3606eB48",
                                ),
                                "USDC", "USD Coin", 6, true,
                                BigInteger("2500000000"),
                                BigDecimal("2500.00"),
                            ),
                            PickerOption(
                                SwapTokenKey(
                                    8453,
                                    "0x000000000000000000000000" +
                                        "000000000000dEaD",
                                ),
                                "VERYLONGMEMECOIN",
                                "Very Long Meme Coin", 18, false,
                                BigInteger("123456789000000000000000"),
                                null,
                            ),
                        ),
                        addressChain = Chain.ETHEREUM,
                        allowAddressEntry = true,
                        onPick = {}, onPickAddress = { _, _ -> },
                    )
                }
            }
        }
    }

    @Test
    fun pickerDark320Font13() {
        phone(dark = true, width = 320, height = 800, fontScale = 1.3f) {
            pickerSheet()
        }
        save("wave10-picker-dark-320-font13.png")
    }

    @Test
    fun pickerLandscapeNight() {
        phone(dark = true, night = true, width = 800, height = 360) {
            pickerSheet()
        }
        save("wave10-picker-landscape-night.png")
    }

    @Test
    fun aboutDark320Font20() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
        }
        save("wave10-about-dark-320-font20.png")
    }

    @Test
    fun aboutNight600() {
        phone(dark = true, night = true, width = 600, height = 960) {
            AboutScreen(onBack = {}, onSecurity = {}, onLicences = {})
        }
        save("wave10-about-night-600.png")
    }

    @Test
    fun xpubDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            padded {
                XpubAddressList(
                    "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5" +
                        "KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLg" +
                        "En6qPLhCUddfndnu8Yq6Y3HygJmeu",
                )
            }
        }
        save("wave10-xpub-dark-320-font13.png")
    }

    @Test
    fun addressSheetNight320Font13() {
        phone(dark = true, night = true, width = 320, height = 700, fontScale = 1.3f) {
            padded {
                AddressSheetContent(
                    "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                ) {}
            }
        }
        save("wave10-address-sheet-night-320-font13.png")
    }
}
