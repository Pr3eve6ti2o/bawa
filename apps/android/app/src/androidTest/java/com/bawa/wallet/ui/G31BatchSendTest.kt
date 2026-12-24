package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.ui.screens.BatchLegView
import com.bawa.wallet.ui.screens.BatchReviewContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G31 / W4-13 — batch send review captures: the mixed state
 * the design is built around (one leg ready, one blocked
 * with its reason, one waiting on its poisoning warning)
 * and the finished state (sent / failed / not sent, all
 * visible). The on-chain execution proof is
 * G31BatchAnvilTest.
 */
@OptIn(ExperimentalTestApi::class)
class G31BatchSendHarnessTest {
    @get:Rule
    val rule = createComposeRule()

    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val anvil0 = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"

    private fun save(bitmap: Bitmap, name: String) {
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun mixedLegs() = listOf(
        BatchLegView(
            recipient = vitalik,
            amountText = "0.25 ETH",
            feeText = "≈ 0.0004 ETH",
            status = BatchLegStatus.READY,
            relationshipText = "First send to this address",
        ),
        BatchLegView(
            recipient = anvil0,
            amountText = "0.50 ETH",
            feeText = null,
            status = BatchLegStatus.BLOCKED,
            blockedReason = "Not enough ETH for this leg plus its fee, on top of the earlier legs.",
        ),
        BatchLegView(
            recipient = vitalik,
            amountText = "0.10 ETH",
            feeText = "≈ 0.0004 ETH",
            status = BatchLegStatus.AWAITING_POISON_ACK,
            needsPoisoningAck = true,
        ),
    )

    @androidx.compose.runtime.Composable
    private fun reviewFixture(dark: Boolean) {
        BawaWalletTheme(darkTheme = dark) {
            Surface(Modifier.size(360.dp, 900.dp)) {
                BatchReviewContent(
                    legs = mixedLegs(),
                    totalAmountText = "0.85 ETH",
                    totalFeeText = "≈ 0.0012 ETH",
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
    }

    @Test
    fun reviewMixedStatesLight() {
        rule.setContent { reviewFixture(dark = false) }
        rule.onNodeWithTag("batch-leg-0").assertExists()
        rule.onNodeWithText("Total to send").assertExists()
        // C2: total figure uses NBSP before the symbol (tabular figures).
        rule.onNodeWithText("0.85", substring = true).assertExists()
        rule.onNodeWithText("Blocked", substring = true).assertExists()
        rule.onNodeWithText("separate transaction", substring = true).assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-batch-review-light.png")
    }

    @Test
    fun reviewMixedStatesDark() {
        rule.setContent { reviewFixture(dark = true) }
        rule.onNodeWithTag("batch-leg-1").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-batch-review-dark.png")
    }

    @Test
    fun reviewFinishedStates() {
        val legs = listOf(
            BatchLegView(
                recipient = vitalik, amountText = "0.25 ETH", feeText = null,
                status = BatchLegStatus.SENT, txHash = "0xabc123",
            ),
            BatchLegView(
                recipient = anvil0, amountText = "0.50 ETH", feeText = null,
                status = BatchLegStatus.FAILED,
                errorText = "Replacement transaction underpriced.",
            ),
            BatchLegView(
                recipient = vitalik, amountText = "0.10 ETH", feeText = null,
                status = BatchLegStatus.NOT_SENT,
            ),
        )
        rule.setContent {
            BawaWalletTheme {
                Surface(Modifier.size(360.dp, 900.dp)) {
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
            }
        }
        rule.onNodeWithTag("batch-summary").assertExists()
        rule.onNodeWithText("1 of 3 sent", substring = true).assertExists()
        rule.onNodeWithText("Not sent").assertExists()
        rule.onNodeWithTag("batch-done").assertExists()
        save(rule.onRoot().captureToImage().asAndroidBitmap(), "g31-batch-done-light.png")
    }
}
