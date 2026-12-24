package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.bawa.wallet.data.AddressBookEntity
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.FeeTier
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.send.TxObservation
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.BatchSendScreen
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.ReplacementReviewContent
import com.bawa.wallet.ui.screens.SendContactChips
import com.bawa.wallet.ui.screens.SendFeeLine
import com.bawa.wallet.ui.screens.SendFeeSheetContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * MAKEOVER III B5 chains/extras captures (test code only).
 * Phone-size harness, public test mnemonic + fabricated
 * fixtures only — no real sends, no signing. Prefix from
 * instrumentation arg "b5prefix" (after-b5-loop1 / after-b5).
 * FLAG_SECURE-safe via captureToImage.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3B5CaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("b5prefix") ?: "after-b5"

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val file = java.io.File(dir, name)
        val roots = rule.onAllNodes(isRoot())
        val bitmap = roots[0].captureToImage()
        file.outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3B5", "SAVED $name ${file.length()}B roots=${roots.fetchSemanticsNodes().size}")
    }

    private fun phone(
        dark: Boolean = false,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                Surface(modifier = Modifier.size(412.dp, 915.dp)) { content() }
            }
        }
        rule.waitForIdle()
        Thread.sleep(800)
    }

    private fun vm(): WalletViewModel = WalletViewModel(
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext
            as com.bawa.wallet.WalletApplication,
    )

    private fun btcItem() = WalletViewModel.NonEvmUi(
        kind = "BTC", name = "Bitcoin", symbol = "BTC",
        address = KeyEngine.btcAddress(SeedMaterial(mnemonic), 0),
        balanceRaw = BigInteger("250000"), decimals = 8,
        usdPrice = BigDecimal("97412.50"),
        usdValue = BigDecimal("243.53"),
    )

    private fun solItem() = WalletViewModel.NonEvmUi(
        kind = "SOL", name = "Solana", symbol = "SOL",
        address = KeyEngine.solAddress(SeedMaterial(mnemonic), 0),
        balanceRaw = BigInteger("1500000000"), decimals = 9,
        usdPrice = BigDecimal("210.00"),
        usdValue = BigDecimal("315.00"),
    )


    private fun scrollDown(times: Int) {
        repeat(times) {
            rule.onRoot().performTouchInput { swipeUp() }
            Thread.sleep(600)
        }
    }

    @Test
    fun captureNonevmDetail() {
        phone { NonEvmScreen(vm(), btcItem(), onBack = {}) }
        Thread.sleep(1_500)
        save("${prefix()}-nonevm-detail.png")
    }

    @Test
    fun captureNonevmDetailDark() {
        phone(dark = true) { NonEvmScreen(vm(), btcItem(), onBack = {}) }
        Thread.sleep(1_500)
        save("${prefix()}-nonevm-detail-dark.png")
    }

    @Test
    fun captureNonevmSend() {
        phone { NonEvmScreen(vm(), solItem(), onBack = {}) }
        Thread.sleep(1_000)
        rule.onNodeWithTag("nonevm-send-open").performScrollTo().performClick()
        Thread.sleep(1_000)
        save("${prefix()}-nonevm-send.png")
    }

    @Test
    fun captureNonevmHistory() {
        // Section directly: detail-page scroll capture kept
        // returning the top fold (recorded in fragment).
        phone {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                com.bawa.wallet.ui.screens.NonEvmHistorySection(
                    WalletViewModel.NonEvmUi(
                        kind = "TON", name = "Toncoin", symbol = "TON",
                        address = "UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ",
                        balanceRaw = BigInteger("1000000000"), decimals = 9,
                        usdPrice = BigDecimal("5.00"),
                        usdValue = BigDecimal("5.00"),
                    ),
                    vm(),
                )
            }
        }
        Thread.sleep(3_000)
        save("${prefix()}-nonevm-history.png")
    }

    @Test
    fun captureSolanaExtras() {
        phone { NonEvmScreen(vm(), solItem(), onBack = {}) }
        Thread.sleep(2_500)
        scrollDown(2)
        Thread.sleep(1_000)
        save("${prefix()}-solana-extras.png")
    }

    @Test
    fun captureSendReview() {
        // Mirrors the real screen: scroll body + pinned
        // Send/swipe in thumb reach (fixture, no action).
        phone {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                Column(
                    modifier = Modifier.weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SendReviewContent(
                        recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                        amountText = "0.5000 ETH",
                        amountUsdText = "$1,542.33",
                        chainName = "Base",
                        chainId = 8453,
                        feeText = "0.00042 ETH",
                        totalText = "0.50042 ETH",
                        relationshipText = "First time sending to this address.",
                        relationshipLevel = ScreenLevel.CAUTION,
                        screen = null,
                        nonce = BigInteger.valueOf(7),
                        symbol = "ETH",
                        accountAddress = account,
                    )
                }
                com.bawa.wallet.ui.screens.HousePrimaryButton(
                    label = "Send 0.5000 ETH",
                    testTag = "send-confirm-cta",
                    onClick = {},
                )
                Spacer(Modifier.height(Spacing.sm))
                com.bawa.wallet.ui.screens.SwipeToConfirm(
                    label = "Swipe to send",
                    armed = true,
                    onConfirm = {},
                    testTagPrefix = "send-swipe-confirm",
                )
            }
        }
        save("${prefix()}-send-review.png")
    }

    @Test
    fun captureSendFee() {
        // Sheet content directly (dialog root capture returns
        // the page behind — B4 lesson); tiers asserted in tree.
        phone {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                SendFeeLine(FeeTier.NORMAL, "0.00042 ETH") {}
                Spacer(Modifier.height(Spacing.xl))
                SendFeeSheetContent(FeeTier.NORMAL, onSelect = {})
            }
        }
        rule.onNodeWithTag("send-fee-tier-normal").assertExists()
        save("${prefix()}-send-fee.png")
    }

    @Test
    fun captureBatchEdit() {
        phone { BatchSendScreen(vm(), initialAsset = null, onBack = {}) }
        Thread.sleep(1_500)
        save("${prefix()}-batch-edit.png")
    }

    @Test
    fun captureBatchReview() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                BatchReviewContent(
                    legs = listOf(
                        BatchLegView(
                            recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                            amountText = "0.10 ETH",
                            feeText = "0.0002 ETH",
                            status = BatchLegStatus.READY,
                            relationshipText = "First time sending to this address.",
                        ),
                        BatchLegView(
                            recipient = "0x1234567890abcdef1234567890abcdef12345678",
                            amountText = "0.15 ETH",
                            feeText = "0.0002 ETH",
                            status = BatchLegStatus.BLOCKED,
                            blockedReason = "insufficient balance for amount plus fee.",
                        ),
                    ),
                    totalAmountText = "0.25 ETH",
                    totalFeeText = "0.0004 ETH",
                    chainName = "Ethereum",
                    batchError = null,
                    startEnabled = false,
                    startBlocker = "Waiting for checks",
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
        save("${prefix()}-batch-review.png")
    }

    @Test
    fun captureContactPicker() {
        val names = listOf("Asha", "Ravi", "Meera", "Kiran", "Zoya", "Dev", "Isha", "Arjun")
        phone {
            Column(
                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
            ) {
                SendContactChips(
                    entries = names.mapIndexed { i, name ->
                        AddressBookEntity(
                            address = "0x" + (i + 1).toString().padStart(40, '0'),
                            name = name,
                        )
                    },
                    onPick = {},
                )
            }
        }
        save("${prefix()}-contact-picker.png")
    }

    private fun result(
        state: TxFinalityState,
        dark: Boolean = false,
        replacement: Boolean = false,
    ) {
        phone(dark = dark) {
            TxResultContent(
                state = state,
                confirmations = if (state == TxFinalityState.CONFIRMED) 3 else 0,
                observation = TxObservation(
                    hash = "0x1234…cdef",
                    receiptStatusOk = when (state) {
                        TxFinalityState.CONFIRMED -> true
                        TxFinalityState.FAILED -> false
                        else -> null
                    },
                ),
                amountLabel = "Intended amount",
                amountText = "0.25 ETH",
                recipientLabel = "Recipient",
                recipientText = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
                networkText = "Base",
                feeText = "0.00042 ETH",
                txHash = "0x1234…cdef",
                explorerUrl = "https://basescan.org/tx/0x1234",
                startedText = "22:13:20 UTC",
                onDone = {},
                onAddNote = {},
                onRetry = {},
                replacementActions = if (replacement) {
                    {
                        com.bawa.wallet.ui.screens.HouseSecondaryButton(
                            label = "Speed up",
                            modifier = Modifier.padding(horizontal = Spacing.xs),
                            testTag = "tx-result-speed-up",
                            onClick = {},
                        )
                    }
                } else {
                    null
                },
            )
        }
        Thread.sleep(1_200)
    }

    @Test
    fun captureResultConfirmed() {
        result(TxFinalityState.CONFIRMED)
        save("${prefix()}-result-confirmed.png")
    }

    @Test
    fun captureResultConfirmedDark() {
        result(TxFinalityState.CONFIRMED, dark = true)
        save("${prefix()}-result-confirmed-dark.png")
    }

    @Test
    fun captureResultPending() {
        result(TxFinalityState.PENDING, replacement = true)
        save("${prefix()}-result-pending.png")
    }

    @Test
    fun captureResultFailed() {
        result(TxFinalityState.FAILED)
        save("${prefix()}-result-failed.png")
    }

    @Test
    fun captureReplacementSpeedup() {
        phone {
            ReplacementReviewContent(
                kind = com.bawa.wallet.send.ReplacementKind.SPEED_UP,
                chainName = "Base",
                nativeSymbol = "ETH",
                currentFeeText = "0.00042 ETH",
                newFeeText = "0.00063 ETH",
                sufficiencyError = null,
                requoteNote = false,
                busy = false,
                onConfirm = {},
                onBack = {},
            )
        }
        save("${prefix()}-replacement-speedup.png")
    }

    @Test
    fun captureReplacementCancel() {
        phone {
            ReplacementReviewContent(
                kind = com.bawa.wallet.send.ReplacementKind.CANCEL,
                chainName = "Base",
                nativeSymbol = "ETH",
                currentFeeText = "0.00042 ETH",
                newFeeText = "0.00050 ETH",
                sufficiencyError = null,
                requoteNote = false,
                busy = false,
                onConfirm = {},
                onBack = {},
            )
        }
        save("${prefix()}-replacement-cancel.png")
    }
}
