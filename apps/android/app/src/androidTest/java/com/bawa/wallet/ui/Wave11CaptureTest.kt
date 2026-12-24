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
import com.bawa.wallet.approvals.ApprovalEntry
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.LicencesScreen
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave11 visual captures (mega 18h): approvals stacked
 * pair / picker long symbol / batch amount figure /
 * licences stack re-shot at the geometries where
 * wave9-live contact sheets showed the defects.
 * Fixtures only, homepage untouched.
 */
class Wave11CaptureTest {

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
    private fun approvals() {
        ApprovalsContent(
            chain = Chain.ETHEREUM,
            entries = listOf(
                ApprovalEntry(
                    chainId = 1,
                    tokenContract =
                        "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                    tokenName = "USD Coin",
                    tokenSymbol = "USDC",
                    tokenDecimals = 6,
                    spender =
                        "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
                    spenderLabel = "LI.FI Diamond",
                    allowance = BigInteger(
                        "115792089237316195423570985008687907853" +
                            "269984665640564039457584007913129639935",
                    ),
                    unlimited = true,
                ),
                ApprovalEntry(
                    chainId = 1,
                    tokenContract =
                        "0x6B175474E89094C44Da98b954EedeAC495271d0F",
                    tokenName = "Dai Stablecoin",
                    tokenSymbol = "DAI",
                    tokenDecimals = 18,
                    spender =
                        "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
                    spenderLabel = null,
                    allowance = BigInteger("250000000000000000000"),
                    unlimited = false,
                ),
            ),
            scanning = false,
            confirming = null,
            busy = false,
            message = null,
            onChain = {},
            onAskRevoke = {},
            onCancelRevoke = {},
            onConfirmRevoke = {},
            onRescan = {},
            onBack = {},
        )
    }

    @Test
    fun approvalsDark320Font20() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            approvals()
        }
        save("wave11-approvals-dark-320-font20.png")
    }

    @Test
    fun approvalsNordLight() {
        phone { approvals() }
        save("wave11-approvals-nord-light.png")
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
        save("wave11-picker-nord-light.png")
    }

    @Test
    fun pickerDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            pickerSheet()
        }
        save("wave11-picker-dark-320-font13.png")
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
        save("wave11-batch-night-360-font13.png")
    }

    @Test
    fun batchDark320Font20() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            batch()
        }
        save("wave11-batch-dark-320-font20.png")
    }

    @Test
    fun licencesDark320Font13() {
        phone(dark = true, width = 320, height = 900, fontScale = 1.3f) {
            LicencesScreen {}
        }
        save("wave11-licences-dark-320-font13.png")
    }

    @Test
    fun licencesNordLight() {
        phone { LicencesScreen {} }
        save("wave11-licences-nord-light.png")
    }
}
