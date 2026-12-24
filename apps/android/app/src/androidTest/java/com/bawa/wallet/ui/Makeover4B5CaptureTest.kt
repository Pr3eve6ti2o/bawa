package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseSecondaryButton
import com.bawa.wallet.ui.screens.NonEvmHistorySection
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.ReplacementCancelledContent
import com.bawa.wallet.ui.screens.ReplacementReviewContent
import com.bawa.wallet.ui.screens.SendContactChips
import com.bawa.wallet.ui.screens.SendFeeLine
import com.bawa.wallet.ui.screens.SendFeeSheetContent
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SwipeToConfirm
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * MAKEOVER IV B5 chains/extras captures (test code only).
 * Harness = real composables, public test mnemonic +
 * fabricated fixtures only — no real sends/signing/funds.
 * Prefix/suffix args: before-b5 / after-b5-loop1 /
 * after-b5, "" or "-dark". captureToImage (FLAG_SECURE).
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B5HarnessCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun arg(name: String, fallback: String): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString(name) ?: fallback

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val account = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    private fun vm(): WalletViewModel = WalletViewModel(
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext
            as com.bawa.wallet.WalletApplication,
    )

    private fun item(
        kind: String, name: String, symbol: String, address: String,
        raw: String, decimals: Int, price: String, value: String,
        known: Boolean = true,
    ) = WalletViewModel.NonEvmUi(
        kind = kind, name = name, symbol = symbol, address = address,
        balanceRaw = BigInteger(raw), decimals = decimals,
        usdPrice = BigDecimal(price), usdValue = BigDecimal(value),
        balanceKnown = known,
    )

    private fun btc() = item(
        "BTC", "Bitcoin", "BTC",
        KeyEngine.btcAddress(SeedMaterial(mnemonic), 0),
        "250000", 8, "97412.50", "243.53",
    )

    private fun sol() = item(
        "SOL", "Solana", "SOL",
        KeyEngine.solAddress(SeedMaterial(mnemonic), 0),
        "1500000000", 9, "210.00", "315.00",
    )

    @Test
    fun captureHarnessStates() {
        val prefix = arg("prefix", "after-b5")
        val suffix = arg("suffix", "").let { if (it == "light") "" else it }
        var state by mutableStateOf("btc-detail")
        val viewModel = vm()
        rule.setContent {
            BawaWalletTheme(darkTheme = suffix == "-dark") {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (state) {
                        "btc-detail", "btc-send" ->
                            NonEvmScreen(viewModel, btc(), onBack = {})
                        "sol-detail", "sol-send", "solana-extras" ->
                            NonEvmScreen(viewModel, sol(), onBack = {})
                        "atom-detail", "atom-send" -> NonEvmScreen(
                            viewModel,
                            item(
                                "ATOM", "Cosmos Hub", "ATOM",
                                "cosmos1hsk6jryyqjfhp5dhc55tc9jtckygx0eph6dd02",
                                "12500000", 6, "8.40", "105.00",
                            ),
                            onBack = {},
                        )
                        "xrp-detail" -> NonEvmScreen(
                            viewModel,
                            item(
                                "XRP", "XRP Ledger", "XRP",
                                "r9cZA1mLK5R5Am25ArfXFmqgNwjZgnfk59",
                                "250000000", 6, "2.40", "600.00",
                            ),
                            onBack = {},
                        )
                        "ton-detail" -> NonEvmScreen(
                            viewModel,
                            item(
                                "TON", "Toncoin", "TON",
                                "UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ",
                                "1000000000", 9, "5.00", "5.00",
                            ),
                            onBack = {},
                        )
                        "btc-unknown" -> NonEvmScreen(
                            viewModel, btc().copy(balanceKnown = false),
                            onBack = {},
                        )
                        "history-ton" -> Column(
                            Modifier.fillMaxSize().padding(Spacing.lg),
                        ) {
                            NonEvmHistorySection(
                                item(
                                    "TON", "Toncoin", "TON",
                                    "UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ",
                                    "1000000000", 9, "5.00", "5.00",
                                ),
                                viewModel,
                            )
                        }
                        "send-review" -> Column(
                            Modifier.fillMaxSize().padding(Spacing.lg),
                        ) {
                            Column(
                                Modifier.weight(1f)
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
                            HousePrimaryButton(
                                label = "Send 0.5000 ETH",
                                testTag = "send-confirm-cta", onClick = {},
                            )
                            Spacer(Modifier.height(Spacing.sm))
                            SwipeToConfirm(
                                label = "Swipe to send", armed = true,
                                onConfirm = {},
                                testTagPrefix = "send-swipe-confirm",
                            )
                        }
                        "send-fee" -> Column(
                            Modifier.fillMaxSize().padding(Spacing.lg),
                        ) {
                            SendFeeLine(FeeTier.NORMAL, "0.00042 ETH") {}
                            Spacer(Modifier.height(Spacing.xl))
                            SendFeeSheetContent(FeeTier.NORMAL, onSelect = {})
                        }
                        "batch-edit" ->
                            BatchSendScreen(viewModel, initialAsset = null, onBack = {})
                        "batch-review" -> Column(
                            Modifier.fillMaxSize().padding(Spacing.lg)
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
                                busy = false, finished = false,
                                onTokenAck = { _, _ -> },
                                onScreenAck = { _, _ -> },
                                onPoisoningReview = {},
                                onRemoveLeg = {},
                                onStart = {}, onBackToEdit = {}, onDone = {},
                            )
                        }
                        "contact-picker" -> Column(
                            Modifier.fillMaxSize().padding(Spacing.lg),
                        ) {
                            SendContactChips(
                                entries = listOf(
                                    "Asha", "Ravi", "Meera", "Kiran",
                                    "Zoya", "Dev", "Isha", "Arjun",
                                ).mapIndexed { i, name ->
                                    AddressBookEntity(
                                        address = "0x" + (i + 1).toString()
                                            .padStart(40, '0'),
                                        name = name,
                                    )
                                },
                                onPick = {},
                            )
                        }
                        "result-confirmed", "result-pending",
                        "result-failed" -> {
                            val finality = when (state) {
                                "result-confirmed" -> TxFinalityState.CONFIRMED
                                "result-failed" -> TxFinalityState.FAILED
                                else -> TxFinalityState.PENDING
                            }
                            TxResultContent(
                                state = finality,
                                confirmations = if (finality == TxFinalityState.CONFIRMED) 3 else 0,
                                observation = TxObservation(
                                    hash = "0x1234…cdef",
                                    receiptStatusOk = when (finality) {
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
                                onDone = {}, onAddNote = {}, onRetry = {},
                                replacementActions = if (finality == TxFinalityState.PENDING) {
                                    {
                                        // Mirrors TxResultScreen host:
                                        // both actions full width.
                                        Column {
                                            HouseSecondaryButton(
                                                label = "Speed up",
                                                modifier = Modifier.fillMaxWidth(),
                                                testTag = "tx-result-speed-up",
                                                onClick = {},
                                            )
                                            Spacer(Modifier.height(Spacing.sm))
                                            HouseSecondaryButton(
                                                label = "Attempt cancel",
                                                modifier = Modifier.fillMaxWidth(),
                                                testTag = "tx-result-attempt-cancel",
                                                onClick = {},
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        "replacement-speedup", "replacement-cancel" ->
                            ReplacementReviewContent(
                                kind = if (state == "replacement-speedup") {
                                    com.bawa.wallet.send.ReplacementKind.SPEED_UP
                                } else {
                                    com.bawa.wallet.send.ReplacementKind.CANCEL
                                },
                                chainName = "Base",
                                nativeSymbol = "ETH",
                                currentFeeText = "0.00042 ETH",
                                newFeeText = if (state == "replacement-speedup") {
                                    "0.00063 ETH"
                                } else {
                                    "0.00050 ETH"
                                },
                                sufficiencyError = null,
                                requoteNote = false,
                                busy = false,
                                onConfirm = {}, onBack = {},
                            )
                        "replacement-cancelled" -> ReplacementCancelledContent(
                            winnerHash = "0x" + "12".repeat(32),
                            networkText = "Base",
                            explorerUrl = "https://basescan.org/tx/0x1234",
                            onDone = {},
                        )
                        else -> Unit
                    }
                }
            }
        }
        fun shot(name: String, waitMs: Long = 1_500) {
            state = name
            Thread.sleep(waitMs)
            rule.waitForIdle()
            saveRootCapture(rule, "$prefix-$name$suffix.png")
        }
        fun sendShot(name: String) {
            state = name
            Thread.sleep(1_500)
            rule.waitForIdle()
            runCatching {
                rule.onNodeWithTag("nonevm-send-open")
                    .performScrollTo().performClick()
            }
            Thread.sleep(1_500)
            rule.waitForIdle()
            saveRootCapture(rule, "$prefix-$name$suffix.png")
        }
        shot("btc-detail", 2_500)
        shot("sol-detail", 2_500)
        shot("atom-detail", 2_000)
        shot("xrp-detail", 2_000)
        shot("ton-detail", 2_500)
        shot("btc-unknown", 2_000)
        sendShot("btc-send")
        sendShot("sol-send")
        sendShot("atom-send")
        shot("history-ton", 9_000)
        state = "solana-extras"
        Thread.sleep(2_500)
        runCatching {
            rule.onNodeWithText("Swap tokens").performScrollTo()
        }
        Thread.sleep(1_000)
        rule.waitForIdle()
        saveRootCapture(rule, "$prefix-solana-extras$suffix.png")
        shot("send-review", 2_000)
        shot("send-fee")
        shot("batch-edit", 2_500)
        shot("batch-review", 2_000)
        shot("contact-picker")
        shot("result-confirmed", 2_000)
        shot("result-pending", 2_000)
        shot("result-failed", 2_000)
        shot("replacement-speedup")
        shot("replacement-cancel")
        shot("replacement-cancelled")
    }
}

/**
 * B5 real-app tour: import public test mnemonic, Send tab
 * (batch door), Home asset rows into a non-EVM detail if a
 * row is reachable — light then dark. Honest states only.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover4B5CaptureTest : Makeover3CaptureBase() {

    private fun prefix(): String =
        androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("prefix") ?: "after-b5"

    private fun unlockB5() {
        if (hasTextNow("Welcome back")) {
            rule.onNode(hasSetTextAction()).performTextInput(password)
            clickText("Unlock")
            rule.waitUntilExactlyOneExists(hasText("Portfolio"), 30_000)
            Thread.sleep(1_500)
        }
    }

    private fun ownSection(name: String, block: () -> Unit) {
        val result = runCatching(block)
        if (result.isSuccess) {
            log("OK $name")
        } else {
            log("FAIL $name: ${result.exceptionOrNull()}")
            runCatching { save("b5-fail-$name.png") }
        }
        runCatching {
            unlockB5()
            var guard = 0
            while (!hasTextNow("Portfolio") && guard < 5) {
                backKey()
                unlockB5()
                guard++
            }
            if (hasTextNow("Portfolio")) clickText("Portfolio")
            unlockB5()
        }
    }

    private fun tour(suffix: String) {
        val p = prefix()
        unlockB5()
        clickText("Portfolio")
        Thread.sleep(3_000)
        ownSection("send-tab$suffix") {
            clickText("Send")
            Thread.sleep(2_500)
            save("$p-real-send$suffix.png")
            // Scam gate (first send): tick ack, continue.
            runCatching {
                clickText("I understand and agree to the terms")
                Thread.sleep(800)
                clickText("Confirm & Finish")
                Thread.sleep(2_500)
                save("$p-real-send-form$suffix.png")
            }
            runCatching {
                clickText("Send to many")
                Thread.sleep(2_000)
                save("$p-real-batch$suffix.png")
            }
        }
        ownSection("btc-row$suffix") {
            clickText("Portfolio")
            Thread.sleep(2_000)
            // Expand small balances if present, then open BTC.
            runCatching { clickText("Small balances") }
            Thread.sleep(1_500)
            clickText("Bitcoin")
            Thread.sleep(3_000)
            save("$p-real-btc-detail$suffix.png")
            runCatching {
                rule.onNodeWithTag("nonevm-send-open")
                    .performScrollTo().performClick()
                Thread.sleep(2_000)
                save("$p-real-btc-send$suffix.png")
            }
        }
    }

    @Test
    fun captureChainsExtrasLightAndDark() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        runCatching {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            ctx.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt(
                com.bawa.wallet.vault.AutoLock.PREF_KEY_MINUTES, 30,
            ).commit()
        }
        clickText("Import recovery phrase")
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        clickText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput(password)
        inputs[1].performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 15_000)
        clickTag("ready-skip")
        rule.waitUntilExactlyOneExists(hasText("Portfolio"), 30_000)
        Thread.sleep(5_000)
        tour("")
        clickText("Settings")
        Thread.sleep(1_200)
        clickTag("settings-hub-appearance")
        clickText("Dark")
        backKey()
        tour("-dark")
        log("DONE ${prefix()}")
    }
}
