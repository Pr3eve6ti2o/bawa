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
import com.bawa.wallet.send.AllowlistPolicy
import com.bawa.wallet.send.ReplacementKind
import com.bawa.wallet.ui.screens.AddressSheetContent
import com.bawa.wallet.ui.screens.AllowlistGateBlock
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.ChainDirectoryPicker
import com.bawa.wallet.ui.screens.LicencesScreen
import com.bawa.wallet.ui.screens.ReplacementReviewContent
import com.bawa.wallet.ui.screens.ScamGateContent
import com.bawa.wallet.ui.screens.SimulationCard
import com.bawa.wallet.ui.screens.SimulationState
import com.bawa.wallet.ui.screens.WatchOnlyNoticeContent
import com.bawa.wallet.ui.screens.XpubAddressList
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave6 visual captures (mega 18h): Licences / Xpub /
 * address sheet / replacement / batch / safety blocks
 * across 320/360/Nord-412/600/landscape, font 1.0-2.0,
 * light/dark/night. Fixtures only, homepage untouched.
 */
class Wave6CaptureTest {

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
    private fun padded(content: @Composable () -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) { content() }
    }

    @Test
    fun licencesNordLight() {
        phone { LicencesScreen {} }
        save("wave6-licences-nord-light.png")
    }

    @Test
    fun licencesDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            LicencesScreen {}
        }
        save("wave6-licences-dark-320-font13.png")
    }

    @Test
    fun licencesNight360Font20() {
        phone(dark = true, night = true, width = 360, fontScale = 2f) {
            LicencesScreen {}
        }
        save("wave6-licences-night-360-font20.png")
    }

    @Test
    fun xpubNordLight() {
        phone {
            padded {
                XpubAddressList(
                    "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu",
                )
            }
        }
        save("wave6-xpub-nord-light.png")
    }

    @Test
    fun xpubDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            padded {
                XpubAddressList(
                    "xpub6DCVMGrdqkJkrRautCvc1Jqpv4hfbyPtSMpZ5KnYDeyggbX3sgFQTT3wjEqF1RtCMazBPhe7gaWYLgEn6qPLhCUddfndnu8Yq6Y3HygJmeu",
                )
            }
        }
        save("wave6-xpub-dark-320-font13.png")
    }

    @Test
    fun addressSheetNordLight() {
        phone {
            padded {
                AddressSheetContent(
                    "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                ) {}
            }
        }
        save("wave6-address-sheet-nord-light.png")
    }

    @Test
    fun addressSheetNight320Font13() {
        phone(
            dark = true, night = true,
            width = 320, height = 700, fontScale = 1.3f,
        ) {
            padded {
                AddressSheetContent(
                    "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                ) {}
            }
        }
        save("wave6-address-sheet-night-320-font13.png")
    }

    @Test
    fun replacementNordLight() {
        phone {
            ReplacementReviewContent(
                kind = ReplacementKind.SPEED_UP,
                chainName = "Ethereum",
                nativeSymbol = "ETH",
                currentFeeText = "0.00042 ETH",
                newFeeText = "0.000123456789 ETH",
                sufficiencyError = null,
                requoteNote = true,
                busy = false,
                onConfirm = {},
                onBack = {},
            )
        }
        save("wave6-replacement-nord-light.png")
    }

    @Test
    fun replacementDark320Font20() {
        phone(dark = true, width = 320, height = 700, fontScale = 2f) {
            ReplacementReviewContent(
                kind = ReplacementKind.CANCEL,
                chainName = "Ethereum",
                nativeSymbol = "ETH",
                currentFeeText = "0.00042 ETH",
                newFeeText = "0.000123456789 ETH",
                sufficiencyError = null,
                requoteNote = false,
                busy = false,
                onConfirm = {},
                onBack = {},
            )
        }
        save("wave6-replacement-dark-320-font20.png")
    }

    @Test
    fun batchNight360Font13() {
        phone(dark = true, night = true, width = 360, fontScale = 1.3f) {
            padded {
                BatchReviewContent(
                    legs = listOf(
                        BatchLegView(
                            recipient = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                            amountText = "1,234.56789 ETH",
                            feeText = "0.00042 ETH",
                            status = BatchLegStatus.AWAITING_POISON_ACK,
                        ),
                        BatchLegView(
                            recipient = "0x000000000000000000000000000000000000dEaD",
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
        save("wave6-batch-night-360-font13.png")
    }

    @Test
    fun safetyBlocks600Dark() {
        phone(dark = true, width = 600, height = 960) {
            padded {
                ScamGateContent("send") {}
                Spacer(Modifier.height(Spacing.lg))
                SimulationCard(
                    SimulationState.Available(
                        BigInteger.valueOf(21000),
                        listOf("Send 0.5 ETH"),
                    ),
                )
                Spacer(Modifier.height(Spacing.lg))
                AllowlistGateBlock(
                    verdict = AllowlistPolicy.Verdict.UNTRUSTED,
                    chainName = "Ethereum",
                    enteredName = null,
                    ack = false,
                    onAck = {},
                    onAddToContacts = {},
                )
                Spacer(Modifier.height(Spacing.lg))
                WatchOnlyNoticeContent("Account 2")
            }
        }
        save("wave6-safety-600-dark.png")
    }

    @Test
    fun safetyBlocksLight320Font20() {
        phone(width = 320, height = 900, fontScale = 2f) {
            padded {
                ScamGateContent("swap") {}
                Spacer(Modifier.height(Spacing.lg))
                SimulationCard(SimulationState.Unavailable)
            }
        }
        save("wave6-safety-light-320-font20.png")
    }

    @Test
    fun chainPickerLandscapeNight() {
        phone(
            dark = true, night = true,
            width = 800, height = 360,
        ) {
            padded { ChainDirectoryPicker(onPick = {}) }
        }
        save("wave6-chainpicker-landscape-night.png")
    }
}
