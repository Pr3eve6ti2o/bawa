package com.bawa.wallet.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.ui.screens.TxResultContent
import com.bawa.wallet.ui.theme.BawaWalletTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * G4: the shared result screen renders the finality states
 * honestly — PENDING shows a clock, never a check; CONFIRMED
 * draws the check and carries the mascot; NOT_VERIFIED keeps
 * the don't-resend warning; FAILED shows the reason. The
 * polling wrapper needs a live chain and is verified per the
 * branch checklist; the content states are pinned here.
 */
class G4TxResultContentTest {

    @get:Rule
    val rule = createComposeRule()

    private fun content(state: TxFinalityState) {
        rule.setContent {
            BawaWalletTheme {
                Surface {
                    TxResultContent(
                        state = state,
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

    private fun save(name: String) = saveRootCapture(rule, name)

    @Test
    fun pendingShowsClockAndNeverACheck() {
        content(TxFinalityState.PENDING)
        rule.onNodeWithTag("tx-result-headline").assertIsDisplayed()
        rule.onNodeWithText("Payment pending").assertIsDisplayed()
        rule.onNodeWithText("Submitted to Base. Waiting for confirmation.").assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithTag("tx-result-check").fetchSemanticsNodes().size,
        )
        save("g4-result-pending.png")
    }

    @Test
    fun confirmedDrawsTheCheck() {
        content(TxFinalityState.CONFIRMED)
        rule.onNodeWithText("Payment confirmed").assertIsDisplayed()
        rule.onNodeWithTag("tx-result-check").assertIsDisplayed()
        save("g4-result-confirmed.png")
    }

    @Test
    fun notVerifiedWarnsAgainstResending() {
        content(TxFinalityState.NOT_VERIFIED)
        rule.onNodeWithText("Payment not verified").assertIsDisplayed()
        rule.onNodeWithText("Don't send it again yet.").assertIsDisplayed()
        save("g4-result-not-verified.png")
    }

    @Test
    fun failedShowsTheHeadline() {
        // AUD-104 adaptation: this case used to assert the
        // caller-supplied failureReason line. That parameter
        // was dead (no production caller supplied it; failure
        // guidance is TxResultPresentation's panel, covered
        // by W22TxStepperTest), so the case now pins the
        // FAILED headline the real screen shows.
        content(TxFinalityState.FAILED)
        rule.onNodeWithText("Payment failed").assertIsDisplayed()
        save("g4-result-failed.png")
    }
}
