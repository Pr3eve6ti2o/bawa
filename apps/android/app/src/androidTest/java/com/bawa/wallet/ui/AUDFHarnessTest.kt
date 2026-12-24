package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.MainActivity
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.BatchRunner
import com.bawa.wallet.send.ConfirmationOutcome
import com.bawa.wallet.send.BatchScreenPresentation
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ReceiptInfo
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.send.ScreenResult
import com.bawa.wallet.send.TxIntent
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.screens.NonEvmRowContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * AUDF batch A (2026-12 re-audit fixes): the instrumented
 * evidence for AUD-001, AUD-002, AUD-005, AUD-006, AUD-007 and
 * AUD-016. The pure rules are JVM-pinned (BatchSendPolicyTest,
 * NonEvmRefreshPolicyTest, SolanaEncodingTest);
 * these classes prove the surfaces and the on-chain behaviour.
 * Harness compositions are labelled as such — they are not
 * real-app captures.
 *
 * AUD-002: the runner's timeout outcome, driven directly.
 */

// F5 (DL-209): split from AUDFBatchATest.kt — one class per file,
// so `-e class <Name>` selects exactly what it names.

@OptIn(ExperimentalTestApi::class)
class AUDFHarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun host(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = Modifier.size(360.dp, 900.dp)) { content() }
            }
        }
    }

    @Test
    fun batchReviewShowsRecipientScreenVerdicts() {
        // AUD-006: a WARNING-rung token verdict and a
        // permanently failed RECIPIENT screen — both computed
        // by prepare and, before the fix, never rendered.
        val tokenScreen = ScreenResult(
            ScreenLevel.CAUTION, listOf("mintable supply"), null,
        )
        val recipientScreen = ScreenResult(
            ScreenLevel.UNAVAILABLE, listOf("screen failed"), FailureKind.PERMANENT,
        )
        val leg = BatchLegView(
            recipient = vitalik,
            amountText = "0.25 ETH",
            feeText = "≈ 0.0004 ETH",
            status = BatchLegStatus.READY,
            screenItems = BatchScreenPresentation.items(tokenScreen, recipientScreen),
            needsRecipientScreenAck = BatchScreenPresentation
                .needsRecipientScreenAck(recipientScreen),
        )
        host {
            BatchReviewContent(
                legs = listOf(leg),
                totalAmountText = "0.25 ETH",
                totalFeeText = "≈ 0.0004 ETH",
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
        rule.onNodeWithText("Token safety (GoPlus): CAUTION", substring = true).assertExists()
        rule.onNodeWithText("Recipient check could not be completed", substring = true)
            .assertExists()
        rule.onNodeWithText("UNSCREENED", substring = true).assertExists()
        rule.onNodeWithTag("batch-recipient-screen-ack-0").assertExists()
        rule.onNodeWithText(
            "This address could not be safety-checked and I want to continue.",
            substring = true,
        ).assertExists()
        save("audf-batch-screen-verdicts.png")
    }

    @Test
    fun batchReviewShowsUnconfirmedLeg() {
        // AUD-002: the finished review's unresolved leg —
        // labelled "Not confirmed yet", carrying the
        // check-before-re-sending instruction, counted as
        // neither sent nor failed.
        val legs = listOf(
            BatchLegView(
                recipient = vitalik, amountText = "0.25 ETH", feeText = null,
                status = BatchLegStatus.SENT, txHash = "0xabc123",
            ),
            BatchLegView(
                recipient = vitalik, amountText = "0.50 ETH", feeText = null,
                status = BatchLegStatus.UNCONFIRMED,
                errorText = BatchRunner.UNCONFIRMED_ERROR,
                txHash = "0xdef456",
            ),
            BatchLegView(
                recipient = vitalik, amountText = "0.10 ETH", feeText = null,
                status = BatchLegStatus.NOT_SENT,
            ),
        )
        host {
            BatchReviewContent(
                legs = legs,
                totalAmountText = "0.85 ETH",
                totalFeeText = "≈ 0.0012 ETH",
                chainName = "Ethereum",
                batchError = null,
                startEnabled = false,
                busy = false,
                finished = true,
                onTokenAck = { _, _ -> },
                onScreenAck = { _, _ -> },
                onPoisoningReview = {},
                onRemoveLeg = {},
                onStart = {},
                onBackToEdit = {},
                onDone = {},
            )
        }
        rule.onNodeWithText("1 of 3 sent", substring = true).assertExists()
        rule.onNodeWithText("Not confirmed yet").assertExists()
        rule.onNodeWithText("may still go through", substring = true).assertExists()
        rule.onNodeWithText("Failed").assertDoesNotExist()
        save("audf-batch-unconfirmed.png")
    }

    @Test
    fun nonEvmUnknownBalanceRowRendersUnavailable() {
        // AUD-016: the failed-read entry renders "—", never a
        // fabricated "0 BTC".
        val entry = WalletViewModel.NonEvmUi(
            kind = "BTC", name = "Bitcoin", symbol = "BTC",
            address = "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6",
            balanceRaw = BigInteger.ZERO, decimals = 8,
            usdPrice = null, usdValue = null, changeH24 = null,
            balanceKnown = false,
        )
        host {
            NonEvmRowContent(
                entry = entry,
                hideBalances = false,
                fiatDisplay = com.bawa.wallet.ui.FiatDisplay.USD_ONLY,
                onClick = {},
            )
        }
        rule.onNodeWithText("— · Bitcoin", substring = true).assertExists()
        rule.onNodeWithText("0 BTC", substring = true).assertDoesNotExist()
        save("audf-nonevm-unknown-row.png")
    }
}
