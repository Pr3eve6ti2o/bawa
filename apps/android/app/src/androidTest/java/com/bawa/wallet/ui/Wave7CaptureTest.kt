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
import androidx.compose.material3.Text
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
import com.bawa.wallet.send.Poisoning
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.swap.PickerOption
import com.bawa.wallet.swap.SwapTokenKey
import com.bawa.wallet.ui.screens.ApprovalsContent
import com.bawa.wallet.ui.screens.DefenseReportContent
import com.bawa.wallet.ui.screens.NoteRow
import com.bawa.wallet.ui.screens.PoisoningOneEndBanner
import com.bawa.wallet.ui.screens.PoisoningTakeoverContent
import com.bawa.wallet.ui.screens.RefreshableList
import com.bawa.wallet.ui.screens.SwapTokenPickerContent
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.screens.WarningCallout
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Rule
import org.junit.Test

/**
 * Wave7 visual captures (mega 18h): swap picker / approvals /
 * poisoning / swipe+notes / pull disc / defense report
 * (frozen, audit capture only) across 320/360/Nord-412/600/
 * landscape, font 1.0-2.0, light/dark/night. Fixtures only,
 * homepage untouched. Solana/NonEvm sections are VM-bound;
 * their live capture rides the quiet-window tour.
 */
class Wave7CaptureTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun phone(
        dark: Boolean = false,
        night: Boolean = false,
        width: Int = 412,
        height: Int = 915,
        fontScale: Float = 1f,
        animatorScale: Float = 1f,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(2f, fontScale),
                LocalAnimatorScale provides animatorScale,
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

    private fun pickerOptions() = listOf(
        PickerOption(
            SwapTokenKey(1, null), "ETH", "Ethereum", 18, true,
            BigInteger("1500000000000000000"), BigDecimal("4500.00"),
        ),
        PickerOption(
            SwapTokenKey(1, "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"),
            "USDC", "USD Coin", 6, true,
            BigInteger("2500000000"), BigDecimal("2500.00"),
        ),
        PickerOption(
            SwapTokenKey(8453, "0x000000000000000000000000000000000000dEaD"),
            "VERYLONGMEMECOIN", "Very Long Meme Coin", 18, false,
            BigInteger("123456789000000000000000"), null,
        ),
    )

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
                        options = pickerOptions(),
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
        save("wave7-picker-nord-light.png")
    }

    @Test
    fun pickerDark320Font13() {
        phone(dark = true, width = 320, height = 700, fontScale = 1.3f) {
            pickerSheet()
        }
        save("wave7-picker-dark-320-font13.png")
    }

    @Test
    fun pickerLandscapeNight() {
        phone(dark = true, night = true, width = 800, height = 360) {
            pickerSheet()
        }
        save("wave7-picker-landscape-night.png")
    }

    @Composable
    private fun approvals() {
        ApprovalsContent(
            chain = Chain.ETHEREUM,
            entries = listOf(
                ApprovalEntry(
                    chainId = 1,
                    tokenContract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                    tokenName = "USD Coin",
                    tokenSymbol = "USDC",
                    tokenDecimals = 6,
                    spender = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE",
                    spenderLabel = "LI.FI Diamond",
                    allowance = BigInteger(
                        "115792089237316195423570985008687907853269984665640564039457584007913129639935",
                    ),
                    unlimited = true,
                ),
                ApprovalEntry(
                    chainId = 1,
                    tokenContract = "0x6B175474E89094C44Da98b954EedeAC495271d0F",
                    tokenName = "Dai Stablecoin",
                    tokenSymbol = "DAI",
                    tokenDecimals = 18,
                    spender = "0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45",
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
    fun approvalsNordLight() {
        phone { approvals() }
        save("wave7-approvals-nord-light.png")
    }

    @Test
    fun approvalsDark320Font20() {
        phone(dark = true, width = 320, height = 900, fontScale = 2f) {
            approvals()
        }
        save("wave7-approvals-dark-320-font20.png")
    }

    @Test
    fun poisoningNordLight() {
        val reference = "0x1234" + "aa".repeat(16) + "cdef"
        val entered = "0x1234" + "bb".repeat(16) + "cdef"
        val match = Poisoning.classify(
            entered, listOf(reference), Poisoning.Family.EVM,
        )!!
        phone {
            padded {
                PoisoningTakeoverContent(
                    match = match, onEdit = {}, onContinue = {},
                )
            }
        }
        save("wave7-poisoning-nord-light.png")
    }

    @Test
    fun poisoningOneEndNight320Font13() {
        val reference = "0x1234" + "aa".repeat(16) + "cdef"
        val entered = "0x1234" + "bb".repeat(16) + "9999"
        val match = Poisoning.classify(
            entered, listOf(reference), Poisoning.Family.EVM,
        )!!
        phone(dark = true, night = true, width = 320, height = 700, fontScale = 1.3f) {
            padded { PoisoningOneEndBanner(match) }
        }
        save("wave7-poisoning-oneend-night-320-font13.png")
    }

    @Test
    fun swipeAndNotes320Font20() {
        phone(width = 320, height = 700, fontScale = 2f) {
            padded {
                WarningCallout(
                    "This recipient was flagged by screening.",
                    ScreenLevel.CAUTION,
                )
                Spacer(Modifier.height(Spacing.lg))
                NoteRow("Simulation is not a guarantee of the outcome.")
                Spacer(Modifier.height(Spacing.lg))
                SwipeToConfirm(
                    label = "Swipe to confirm send",
                    armed = true,
                    onConfirm = {},
                )
                Spacer(Modifier.height(Spacing.lg))
                SwipeToConfirm(
                    label = "Swipe to confirm send",
                    armed = false,
                    onConfirm = {},
                )
            }
        }
        save("wave7-swipe-notes-320-font20.png")
    }

    @Test
    fun swipeAndNotes600Dark() {
        phone(dark = true, width = 600, height = 960) {
            padded {
                NoteRow("Token safety could not be checked just now.")
                Spacer(Modifier.height(Spacing.lg))
                SwipeToConfirm(
                    label = "Swipe to swap",
                    armed = true,
                    onConfirm = {},
                )
            }
        }
        save("wave7-swipe-notes-600-dark.png")
    }

    @Test
    fun pullDiscReducedMotionDark() {
        phone(dark = true, animatorScale = 0f) {
            RefreshableList(
                isRefreshing = true,
                onRefresh = {},
                testTag = "wave7-pull",
            ) {
                padded {
                    Text(
                        "Assets",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
        save("wave7-pull-disc-dark.png")
    }

    @Test
    fun defenseReport360Dark() {
        val rows = DefensePolicy.rows(
            screeningOn = true,
            calldataOn = true,
            relationshipOn = false,
            ceilingPct = 5,
            gateSend = false,
            gateSwap = true,
            gateReveal = false,
            lastScreen = null,
            allowlistOn = false,
        )
        phone(dark = true, width = 360) {
            padded { DefenseReportContent(rows) }
        }
        save("wave7-defense-report-360-dark.png")
    }

    @Test
    fun defenseReport320Font13Night() {
        val rows = DefensePolicy.rows(
            screeningOn = false,
            calldataOn = true,
            relationshipOn = true,
            ceilingPct = 10,
            gateSend = true,
            gateSwap = false,
            gateReveal = true,
            lastScreen = null,
            allowlistOn = true,
        )
        phone(dark = true, night = true, width = 320, height = 900, fontScale = 1.3f) {
            padded { DefenseReportContent(rows) }
        }
        save("wave7-defense-report-night-320-font13.png")
    }
}
