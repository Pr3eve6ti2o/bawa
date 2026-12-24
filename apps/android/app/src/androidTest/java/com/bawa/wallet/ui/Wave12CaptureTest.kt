package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.screens.XpubAddressList
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave12 visual captures (mega 18h): batch leg header /
 * fee unit, picker long symbol, xpub mono address
 * re-shot at the geometries where wave11 shots2 showed
 * the defects, plus Nord/landscape/600dp themes.
 * Fixtures only, homepage untouched.
 */
class Wave12CaptureTest {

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
    private fun pickerSheet() {
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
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
                                    8453,
                                    "0x000000000000000000000000000000" +
                                        "000000dEaD",
                                ),
                                "VERYLONGMEMECOIN",
                                "Very Long Meme Coin", 18, false,
                                BigInteger(
                                    "123456789000000000000000",
                                ),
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
    fun pickerNordLight() {
        phone { pickerSheet() }
        save("wave12-picker-nord-light.png")
    }

    @Test
    fun pickerDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            pickerSheet()
        }
        save("wave12-picker-dark-320-font13.png")
    }

    @Composable
    private fun batch() {
        padded {
            BatchReviewContent(
                legs = listOf(
                    BatchLegView(
                        recipient =
                            "0xF278cF59F82eDcf871d630F28EcC8056" +
                                "f25C1cdb",
                        amountText = "1,234.56789 ETH",
                        feeText = "0.00042 ETH",
                        status = BatchLegStatus.AWAITING_POISON_ACK,
                    ),
                    BatchLegView(
                        recipient =
                            "0x000000000000000000000000000000" +
                                "000000dEaD",
                        amountText = "0.5 ETH",
                        feeText = "0.00042 ETH",
                        status = BatchLegStatus.READY,
                    ),
                ),
                totalAmountText = "1,235.06789 ETH",
                totalFeeText = "0.00084 ETH",
                chainName = "Ethereum",
                batchError = null,
                startEnabled = false,
                busy = false,
                finished = false,
                onTokenAck = { _, _ -> },
                onScreenAck = { _, _ -> },
                onPoisoningReview = {},
                onRemoveLeg = {},
                onStart = {},
                onBackToEdit = {},
                onDone = {},
            )
        }
    }

    @Test
    fun batchNight360Font13() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            batch()
        }
        save("wave12-batch-night-360-font13.png")
    }

    @Test
    fun batchDark320Font20() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            batch()
        }
        save("wave12-batch-dark-320-font20.png")
    }


    @Test
    fun batchNordLight() {
        phone { batch() }
        save("wave12-batch-nord-light.png")
    }

    @Test
    fun pickerLandscapeNight() {
        phone(dark = true, night = true, width = 800, height = 360) {
            pickerSheet()
        }
        save("wave12-picker-landscape-night.png")
    }

    @Composable
    private fun xpub() {
        padded {
            XpubAddressList(
                "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5" +
                    "KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLg" +
                    "En6qPLhCUddfndnu8Yq6Y3HygJmeu",
            )
        }
    }

    @Test
    fun xpubDark320Font13() {
        phone(dark = true, width = 320, height = 900, fontScale = 1.3f) {
            xpub()
        }
        save("wave12-xpub-dark-320-font13.png")
    }

    @Test
    fun xpubNight600Font20() {
        phone(
            dark = true, night = true, width = 600,
            height = 900, fontScale = 2f,
        ) { xpub() }
        save("wave12-xpub-night-600-font20.png")
    }

    @Test
    fun xpubNordLight() {
        phone { xpub() }
        save("wave12-xpub-nord-light.png")
    }
}
