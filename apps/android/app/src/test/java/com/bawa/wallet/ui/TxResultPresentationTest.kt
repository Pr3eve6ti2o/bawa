package com.bawa.wallet.ui

import com.bawa.wallet.R
import com.bawa.wallet.send.TxFinalityState
import com.bawa.wallet.send.TxObservation
import com.bawa.wallet.ui.screens.TxFailureClass
import com.bawa.wallet.ui.screens.TxGuidanceLine
import com.bawa.wallet.ui.screens.TxResultPresentation
import com.bawa.wallet.ui.screens.TxStepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W2-2: the stepper is a presentation of G4's six-state
 * finality contract — Submitting → Pending → Confirmed, with
 * Not verified / Failed replacing the outcome node as terminal
 * branches. Guidance is per failure class: only what the
 * observation actually proves.
 */
class TxResultPresentationTest {

    private fun labels(state: TxFinalityState) =
        TxResultPresentation.steps(state).map { it.labelRes }

    private fun statuses(state: TxFinalityState) =
        TxResultPresentation.steps(state).map { it.status }

    @Test
    fun submittingAndCheckingSitOnTheFirstStep() {
        assertEquals(listOf(R.string.result_broadcasting, R.string.result_confirming, R.string.result_confirmed), labels(TxFinalityState.SUBMITTING))
        assertEquals(
            listOf(TxStepStatus.CURRENT, TxStepStatus.UPCOMING, TxStepStatus.UPCOMING),
            statuses(TxFinalityState.SUBMITTING),
        )
        // Checking submission is still resolving the first step —
        // a timeout never advances or fails the stepper.
        assertEquals(statuses(TxFinalityState.SUBMITTING), statuses(TxFinalityState.CHECKING_SUBMISSION))
    }

    @Test
    fun pendingAdvancesToTheMiddleStep() {
        assertEquals(
            listOf(TxStepStatus.COMPLETE, TxStepStatus.CURRENT, TxStepStatus.UPCOMING),
            statuses(TxFinalityState.PENDING),
        )
    }

    @Test
    fun confirmedCompletesEveryStep() {
        assertEquals(
            listOf(TxStepStatus.COMPLETE, TxStepStatus.COMPLETE, TxStepStatus.COMPLETE),
            statuses(TxFinalityState.CONFIRMED),
        )
    }

    @Test
    fun terminalBranchesReplaceTheOutcomeNode() {
        assertEquals(listOf(R.string.result_broadcasting, R.string.result_confirming, R.string.result_not_verified), labels(TxFinalityState.NOT_VERIFIED))
        assertEquals(TxStepStatus.TERMINAL, statuses(TxFinalityState.NOT_VERIFIED).last())
        assertEquals(listOf(R.string.result_broadcasting, R.string.result_confirming, R.string.result_failed), labels(TxFinalityState.FAILED))
        assertEquals(TxStepStatus.TERMINAL, statuses(TxFinalityState.FAILED).last())
    }

    @Test
    fun failureClassFollowsTheObservationsOwnEvidence() {
        assertEquals(
            TxFailureClass.NOT_SUBMITTED,
            TxResultPresentation.failureClass(TxObservation(provenNotSubmitted = true)),
        )
        assertEquals(
            TxFailureClass.RECEIPT_FAILED,
            TxResultPresentation.failureClass(
                TxObservation(hash = "0xabc", receiptStatusOk = false),
            ),
        )
        assertEquals(
            TxFailureClass.MISMATCHED,
            TxResultPresentation.failureClass(
                TxObservation(hash = "0xabc", receiptStatusOk = true, paymentMatches = false),
            ),
        )
        assertEquals(
            TxFailureClass.SUBMISSION_UNREACHABLE,
            TxResultPresentation.failureClass(TxObservation(broadcastTimedOut = true)),
        )
        // A plain broadcast acknowledgement supports no class.
        assertEquals(
            TxFailureClass.NONE,
            TxResultPresentation.failureClass(TxObservation(hash = "0xabc")),
        )
        assertEquals(TxFailureClass.UNKNOWN, TxResultPresentation.failureClass(null))
    }

    @Test
    fun receiptFailedGuidanceNamesTheFailedReceipt() {
        val guidance = TxResultPresentation.guidance(
            TxFinalityState.FAILED,
            TxObservation(hash = "0xabc", receiptStatusOk = false),
            "Base",
        )!!
        assertEquals(TxFailureClass.RECEIPT_FAILED, guidance.failureClass)
        assertTrue(guidance.lines.contains(TxGuidanceLine.Res(R.string.result_guidance_receipt_failed)))
        assertTrue(guidance.lines.contains(TxGuidanceLine.Res(R.string.result_guidance_open_explorer_before_retry, listOf("Base"))))
    }

    @Test
    fun receiptFailedGuidanceStatesTheFeeWasCharged() {
        // PR-6 (plan 4.2): for the reverted class the fee
        // fact is stated definitively — the shared
        // RevertedFeePolicy line, verbatim — because a failed
        // receipt is chain proof the fee was taken and the
        // payment did not move. The proven-not-submitted
        // class carries no such line: nothing was charged.
        val reverted = TxResultPresentation.guidance(
            TxFinalityState.FAILED,
            TxObservation(hash = "0xabc", receiptStatusOk = false),
            "Base",
        )!!
        assertTrue(
            reverted.lines.contains(
                TxGuidanceLine.Raw(com.bawa.wallet.history.RevertedFeePolicy.LINE),
            ),
        )
        assertTrue(
            com.bawa.wallet.history.RevertedFeePolicy.LINE.contains("still paid the network fee"),
        )
        val notSubmitted = TxResultPresentation.guidance(
            TxFinalityState.FAILED,
            TxObservation(provenNotSubmitted = true),
            "Base",
        )!!
        assertFalse(
            notSubmitted.lines.contains(
                TxGuidanceLine.Raw(com.bawa.wallet.history.RevertedFeePolicy.LINE),
            ),
        )
    }

    @Test
    fun notSubmittedGuidanceSaysTheAttemptCannotSettle() {
        val guidance = TxResultPresentation.guidance(
            TxFinalityState.FAILED,
            TxObservation(provenNotSubmitted = true),
            "Base",
        )!!
        assertEquals(TxFailureClass.NOT_SUBMITTED, guidance.failureClass)
        assertTrue(guidance.lines.contains(TxGuidanceLine.Res(R.string.result_guidance_not_submitted)))
    }

    @Test
    fun mismatchedGuidanceExplainsTheMatchFailure() {
        val guidance = TxResultPresentation.guidance(
            TxFinalityState.NOT_VERIFIED,
            TxObservation(hash = "0xabc", receiptStatusOk = true, paymentMatches = false),
            "Base",
        )!!
        assertEquals(TxFailureClass.MISMATCHED, guidance.failureClass)
        assertTrue(guidance.lines.contains(TxGuidanceLine.Res(R.string.result_guidance_mismatched_receipt)))
        assertTrue(guidance.lines.contains(TxGuidanceLine.Res(R.string.result_guidance_dont_send_again_compare)))
    }

    @Test
    fun unreachableGuidanceCoversTheBroadcastTimeout() {
        val guidance = TxResultPresentation.guidance(
            TxFinalityState.CHECKING_SUBMISSION,
            TxObservation(broadcastTimedOut = true),
            "Base",
        )!!
        assertEquals(TxFailureClass.SUBMISSION_UNREACHABLE, guidance.failureClass)
        assertTrue(guidance.lines.contains(TxGuidanceLine.Res(R.string.result_guidance_broadcast_timed_out, listOf("Base"))))
    }

    @Test
    fun retryOfferedOnlyWhenFailureProvesTheAttemptCannotSettle() {
        // GP-B (§3.12): the two provable classes — the attempt
        // was never submitted, or the network recorded a
        // failed receipt. Both are terminal and cannot settle.
        assertTrue(
            TxResultPresentation.showsRetry(
                TxFinalityState.FAILED,
                TxObservation(provenNotSubmitted = true),
            ),
        )
        assertTrue(
            TxResultPresentation.showsRetry(
                TxFinalityState.FAILED,
                TxObservation(hash = "0xabc", receiptStatusOk = false),
            ),
        )
    }

    @Test
    fun retryWithheldForUnclassifiableFailure() {
        // A FAILED the observation cannot classify might have
        // settled — no retry. The mismatched class belongs to
        // NOT_VERIFIED's guidance, never to a resend.
        assertFalse(TxResultPresentation.showsRetry(TxFinalityState.FAILED, null))
        assertFalse(
            TxResultPresentation.showsRetry(
                TxFinalityState.FAILED,
                TxObservation(hash = "0xabc"),
            ),
        )
        assertFalse(
            TxResultPresentation.showsRetry(
                TxFinalityState.FAILED,
                TxObservation(hash = "0xabc", receiptStatusOk = true, paymentMatches = false),
            ),
        )
        assertFalse(
            TxResultPresentation.showsRetry(
                TxFinalityState.FAILED,
                TxObservation(broadcastTimedOut = true),
            ),
        )
    }

    @Test
    fun retryWithheldForEveryNonFailedState() {
        // The asymmetry is the safety property: even with a
        // proven-not-submitted observation in hand, no state
        // other than FAILED ever offers the action — PENDING
        // and CHECKING may still settle, NOT_VERIFIED may have
        // settled as something else.
        val proven = TxObservation(provenNotSubmitted = true)
        assertFalse(TxResultPresentation.showsRetry(TxFinalityState.SUBMITTING, proven))
        assertFalse(TxResultPresentation.showsRetry(TxFinalityState.CHECKING_SUBMISSION, proven))
        assertFalse(TxResultPresentation.showsRetry(TxFinalityState.PENDING, proven))
        assertFalse(TxResultPresentation.showsRetry(TxFinalityState.NOT_VERIFIED, proven))
        assertFalse(TxResultPresentation.showsRetry(TxFinalityState.CONFIRMED, proven))
    }

    @Test
    fun settledAndWaitingStatesHaveNoGuidancePanel() {
        assertNull(TxResultPresentation.guidance(TxFinalityState.SUBMITTING, TxObservation(), "Base"))
        assertNull(
            TxResultPresentation.guidance(
                TxFinalityState.PENDING, TxObservation(hash = "0xabc"), "Base",
            ),
        )
        assertNull(
            TxResultPresentation.guidance(
                TxFinalityState.CONFIRMED,
                TxObservation(hash = "0xabc", receiptStatusOk = true, paymentMatches = true, confirmations = 2),
                "Base",
            ),
        )
    }
}
