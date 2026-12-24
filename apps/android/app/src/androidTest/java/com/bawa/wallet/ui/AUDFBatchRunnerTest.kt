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
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.nonevm.NonEvmSigner
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.send.BatchLegStatus
import com.bawa.wallet.send.BatchRunner
import com.bawa.wallet.send.ConfirmationOutcome
import com.bawa.wallet.send.BatchScreenPresentation
import com.bawa.wallet.send.FailureKind
import com.bawa.wallet.send.ReceiptInfo
import com.bawa.wallet.send.RecipientProbeResult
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

class AUDFBatchRunnerTest {

    private fun intent(nonce: Long) = TxIntent(
        chainId = 1, from = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
        to = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
        value = BigInteger.ONE, data = ByteArray(0),
        nonce = BigInteger.valueOf(nonce),
        gasLimit = BigInteger.valueOf(21_000), maxFeePerGas = BigInteger.TWO,
        maxPriorityFeePerGas = BigInteger.ONE, l1Fee = BigInteger.ZERO,
    )

    @Test
    fun timedOutLegIsUnconfirmedAndStopsTheQueue() = runBlocking {
        // The register's sketch asks for an Anvil batch leg
        // whose confirmation times out; SendService's own
        // confirmation wait is 120 s, so a live automine-off
        // drive would hold the suite for two minutes to reach
        // the same branch the batch UI reaches through its
        // typed TimedOut outcome (Wave 1C / qr-send F21 — the
        // pre-fix null-receipt conversion and timeout-message
        // routes are both retired). The runner is driven
        // directly with that outcome instead — the branch
        // under test is identical, and the JVM suite pins the
        // typed route too.
        var executed = 0
        val outcomes = BatchRunner.run(
            resolveLine = { it.resolve(InstrumentationRegistry.getInstrumentation().targetContext) },
            legCount = 3,
            prepare = { intent(it.toLong()) },
            execute = { executed++; "0xhash$executed" },
            awaitOutcome = { ConfirmationOutcome.TimedOut },
        )
        assertEquals(BatchLegStatus.UNCONFIRMED, outcomes[0].status)
        assertEquals("0xhash1", outcomes[0].txHash)
        assertTrue(outcomes[0].error!!.contains("may still go through"))
        assertEquals(BatchLegStatus.NOT_SENT, outcomes[1].status)
        assertEquals(BatchLegStatus.NOT_SENT, outcomes[2].status)
        assertEquals("later legs never execute", 1, executed)
    }

    @Test
    fun confirmedLegsStillSendInOrder() = runBlocking {
        val outcomes = BatchRunner.run(
            resolveLine = { it.resolve(InstrumentationRegistry.getInstrumentation().targetContext) },
            legCount = 2,
            prepare = { intent(it.toLong()) },
            execute = { "0xhash" },
            awaitOutcome = {
                ConfirmationOutcome.Mined(
                    ReceiptInfo("0xhash", statusOk = true, blockNumber = 1, confirmations = 1),
                )
            },
        )
        assertEquals(BatchLegStatus.SENT, outcomes[0].status)
        assertEquals(BatchLegStatus.SENT, outcomes[1].status)
    }
}
