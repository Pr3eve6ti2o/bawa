package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.send.TxObservation
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * W2-2: the result screen presents G4's finality contract as a
 * stepper (Submitting → Pending → outcome) and replaces the
 * bare FAILED status with per-class guidance. State semantics
 * are G4's — this class pins the presentation only.
 */
class W22TxStepperTest {

    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) = saveRootCapture(rule, name)

    private fun content(state: TxFinalityState, observation: TxObservation?) {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    TxResultContent(
                        state = state,
                        observation = observation,
                        confirmations = if (state == TxFinalityState.PENDING) 0 else 3,
                        amountLabel = "Intended amount",
                        amountText = "0.25 ETH",
                        recipientLabel = "Recipient",
                        recipientText = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
                        networkText = "Base",
                        feeText = "0.00042 ETH",
                        txHash = "0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
                        explorerUrl = "https://basescan.org/tx/0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef",
                        startedText = "22:13:20 UTC",
                        onDone = {},
                        onAddNote = {},
                    )
                }
            }
        }
    }

    @Test
    fun pendingShowsTheMiddleStepCurrent() {
        content(TxFinalityState.PENDING, TxObservation(hash = "0xabc"))
        rule.onNodeWithTag("tx-result-stepper").assertIsDisplayed()
        rule.onNodeWithContentDescription("Submitting: completed").assertIsDisplayed()
        rule.onNodeWithContentDescription("Pending: in progress").assertIsDisplayed()
        rule.onNodeWithContentDescription("Confirmed: waiting").assertIsDisplayed()
        save("w22-stepper-pending.png")
    }

    @Test
    fun confirmedCompletesTheStepper() {
        content(
            TxFinalityState.CONFIRMED,
            TxObservation(hash = "0xabc", receiptStatusOk = true, paymentMatches = true, confirmations = 3),
        )
        rule.onNodeWithContentDescription("Confirmed: completed").assertIsDisplayed()
        save("w22-stepper-confirmed.png")
    }

    @Test
    fun receiptFailedShowsDesignedGuidance() {
        content(
            TxFinalityState.FAILED,
            TxObservation(hash = "0xabc", receiptStatusOk = false),
        )
        rule.onNodeWithContentDescription("Failed: ended here").assertIsDisplayed()
        rule.onNodeWithTag("tx-result-guidance").assertIsDisplayed()
        rule.onNodeWithText("What happened").assertIsDisplayed()
        rule.onNodeWithText(
            "The network recorded this transaction with a failed receipt, so the intended payment did not complete.",
        ).assertIsDisplayed()
        save("w22-stepper-failed.png")
    }

    @Test
    fun notVerifiedShowsTheMismatchGuidance() {
        content(
            TxFinalityState.NOT_VERIFIED,
            TxObservation(hash = "0xabc", receiptStatusOk = true, paymentMatches = false),
        )
        rule.onNodeWithContentDescription("Not verified: ended here").assertIsDisplayed()
        rule.onNodeWithText("Why this is not verified").assertIsDisplayed()
        rule.onNodeWithText(
            "The network's receipt is successful, but the transaction it records does not match the recipient, amount or data you reviewed.",
            substring = true,
        ).assertExists()
        save("w22-stepper-not-verified.png")
    }

    @Test
    fun checkingSubmissionShowsTheUnreachableGuidance() {
        content(
            TxFinalityState.CHECKING_SUBMISSION,
            TxObservation(broadcastTimedOut = true),
        )
        rule.onNodeWithContentDescription("Submitting: in progress").assertIsDisplayed()
        rule.onNodeWithText("What to check").assertIsDisplayed()
        rule.onNodeWithText(
            "The broadcast timed out, so the wallet could not tell whether Base received this payment.",
        ).assertIsDisplayed()
        save("w22-stepper-checking.png")
    }
}
