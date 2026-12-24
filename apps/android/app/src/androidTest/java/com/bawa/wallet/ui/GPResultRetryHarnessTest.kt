package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.send.TxObservation
import com.bawa.wallet.ui.screens.TxResultContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * GP-B verification (gap pass GP-2, §3.12), harness half:
 * with a host-supplied onRetry, the shared result surface
 * renders "Review and try again" ONLY when the state is
 * FAILED and the observation proves the attempt cannot
 * settle (RECEIPT_FAILED / NOT_SUBMITTED). The negative
 * legs pin the asymmetry with a proven-not-submitted
 * observation in hand: PENDING and NOT_VERIFIED still show
 * no retry (the state gate dominates the class), and an
 * unclassifiable FAILED shows none either.
 */
class GPResultRetryHarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun content(
        state: TxFinalityState,
        observation: TxObservation?,
        onRetry: () -> Unit,
    ) {
        rule.setContent {
            BawaWalletTheme {
                Surface(modifier = androidx.compose.ui.Modifier.size(360.dp, 1100.dp)) {
                    TxResultContent(
                        state = state,
                        confirmations = 0,
                        observation = observation,
                        amountLabel = "Intended amount",
                        amountText = "10 GAP",
                        recipientLabel = "Recipient",
                        recipientText = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
                        networkText = "Anvil Local",
                        feeText = "0.00021 ETH",
                        txHash = observation?.hash,
                        explorerUrl = null,
                        startedText = "Just now",
                        onDone = {},
                        onRetry = onRetry,
                    )
                }
            }
        }
    }

    @Test
    fun failedReceiptShowsRetryAndFires() {
        var retries = 0
        content(
            TxFinalityState.FAILED,
            TxObservation(hash = "0x" + "ab".repeat(32), receiptStatusOk = false),
            onRetry = { retries++ },
        )
        rule.onNodeWithTag("tx-result-retry").assertExists()
        save("gp-result-failed-retry.png")
        rule.onNodeWithTag("tx-result-retry").performScrollTo().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun failedNotSubmittedShowsRetry() {
        content(
            TxFinalityState.FAILED,
            TxObservation(hash = null, provenNotSubmitted = true),
            onRetry = {},
        )
        rule.onNodeWithTag("tx-result-retry").assertExists()
    }

    @Test
    fun pendingShowsNoRetry() {
        content(
            TxFinalityState.PENDING,
            TxObservation(hash = "0x" + "ab".repeat(32), provenNotSubmitted = true),
            onRetry = {},
        )
        rule.onNodeWithTag("tx-result-retry").assertDoesNotExist()
    }

    @Test
    fun notVerifiedShowsNoRetry() {
        content(
            TxFinalityState.NOT_VERIFIED,
            TxObservation(
                hash = "0x" + "ab".repeat(32),
                receiptStatusOk = true,
                paymentMatches = false,
                provenNotSubmitted = true,
            ),
            onRetry = {},
        )
        rule.onNodeWithTag("tx-result-retry").assertDoesNotExist()
    }

    @Test
    fun failedUnclassifiableShowsNoRetry() {
        content(TxFinalityState.FAILED, null, onRetry = {})
        rule.onNodeWithTag("tx-result-retry").assertDoesNotExist()
    }

    @Test
    fun confirmedShowsNoRetry() {
        content(
            TxFinalityState.CONFIRMED,
            TxObservation(hash = "0x" + "ab".repeat(32), receiptStatusOk = false),
            onRetry = {},
        )
        rule.onNodeWithTag("tx-result-retry").assertDoesNotExist()
    }
}
