package com.bawa.wallet.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * G4: the six-state finality contract (GPT-03 §7). The load-
 * bearing rules: a broadcast acknowledgement alone is PENDING,
 * never CONFIRMED; CONFIRMED needs a successful receipt, at
 * least one confirmation, AND a positive reviewed-payment
 * match; a mined transaction that cannot be matched is
 * NOT_VERIFIED; FAILED needs proof (proven non-submission or
 * a failed receipt) — a timeout is CHECKING_SUBMISSION.
 */
class TxFinalityPolicyTest {

    private fun decide(o: TxObservation) = TxFinalityPolicy.decide(o)

    @Test
    fun nothingObservedYetIsSubmitting() {
        assertEquals(TxFinalityState.SUBMITTING, decide(TxObservation()))
    }

    @Test
    fun broadcastTimeoutIsCheckingSubmissionNeverFailed() {
        assertEquals(
            TxFinalityState.CHECKING_SUBMISSION,
            decide(TxObservation(broadcastTimedOut = true)),
        )
    }

    @Test
    fun broadcastAckAloneIsPendingNeverConfirmed() {
        assertEquals(
            TxFinalityState.PENDING,
            decide(TxObservation(hash = "0xabc")),
        )
    }

    @Test
    fun minedButUnmatchedIsPendingWhileMatchIsUnknown() {
        assertEquals(
            TxFinalityState.PENDING,
            decide(
                TxObservation(
                    hash = "0xabc", receiptStatusOk = true,
                    confirmations = 3, paymentMatches = null,
                ),
            ),
        )
    }

    @Test
    fun minedAndMatchedWithAConfirmationIsConfirmed() {
        assertEquals(
            TxFinalityState.CONFIRMED,
            decide(
                TxObservation(
                    hash = "0xabc", receiptStatusOk = true,
                    confirmations = 1, paymentMatches = true,
                ),
            ),
        )
    }

    @Test
    fun matchedButZeroConfirmationsIsNotYetConfirmed() {
        assertEquals(
            TxFinalityState.PENDING,
            decide(
                TxObservation(
                    hash = "0xabc", receiptStatusOk = true,
                    confirmations = 0, paymentMatches = true,
                ),
            ),
        )
    }

    @Test
    fun minedButDifferentPaymentIsNotVerified() {
        assertEquals(
            TxFinalityState.NOT_VERIFIED,
            decide(
                TxObservation(
                    hash = "0xabc", receiptStatusOk = true,
                    confirmations = 5, paymentMatches = false,
                ),
            ),
        )
    }

    @Test
    fun failedReceiptIsFailed() {
        assertEquals(
            TxFinalityState.FAILED,
            decide(
                TxObservation(
                    hash = "0xabc", receiptStatusOk = false,
                    confirmations = 2, paymentMatches = true,
                ),
            ),
        )
    }

    @Test
    fun provenNotSubmittedIsFailed() {
        assertEquals(
            TxFinalityState.FAILED,
            decide(TxObservation(provenNotSubmitted = true)),
        )
    }

    @Test
    fun terminalStatesAreConfirmedNotVerifiedFailed() {
        assertTrue(TxFinalityPolicy.isTerminal(TxFinalityState.CONFIRMED))
        assertTrue(TxFinalityPolicy.isTerminal(TxFinalityState.NOT_VERIFIED))
        assertTrue(TxFinalityPolicy.isTerminal(TxFinalityState.FAILED))
        assertFalse(TxFinalityPolicy.isTerminal(TxFinalityState.SUBMITTING))
        assertFalse(TxFinalityPolicy.isTerminal(TxFinalityState.CHECKING_SUBMISSION))
        assertFalse(TxFinalityPolicy.isTerminal(TxFinalityState.PENDING))
    }

    @Test
    fun headlinesMatchTheSpecContract() {
        assertEquals("Submitting payment…", TxFinalityPolicy.headline(TxFinalityState.SUBMITTING))
        assertEquals("Checking submission", TxFinalityPolicy.headline(TxFinalityState.CHECKING_SUBMISSION))
        assertEquals("Payment pending", TxFinalityPolicy.headline(TxFinalityState.PENDING))
        assertEquals("Payment confirmed", TxFinalityPolicy.headline(TxFinalityState.CONFIRMED))
        assertEquals("Payment not verified", TxFinalityPolicy.headline(TxFinalityState.NOT_VERIFIED))
        assertEquals("Payment failed", TxFinalityPolicy.headline(TxFinalityState.FAILED))
        // The two states that must warn against a resend, in the
        // spec's words.
        assertTrue(
            TxFinalityPolicy.supportingLine(TxFinalityState.CHECKING_SUBMISSION, "Base")
                .contains("Don't send it again yet."),
        )
        assertTrue(
            TxFinalityPolicy.supportingLine(TxFinalityState.NOT_VERIFIED, "Base")
                .contains("Don't send it again yet."),
        )
    }

    @Test
    fun matchComparesDestinationValueAndCalldata() {
        val to = "0x1111111111111111111111111111111111111111"
        assertEquals(
            true,
            TxFinalityPolicy.matchesReviewed(to, BigInteger.TEN, "0x", to.uppercase(), BigInteger.TEN, "0x"),
        )
        // A different recipient, value or payload is a mismatch.
        assertEquals(
            false,
            TxFinalityPolicy.matchesReviewed(to, BigInteger.TEN, "0x", "0x2222222222222222222222222222222222222222", BigInteger.TEN, "0x"),
        )
        assertEquals(
            false,
            TxFinalityPolicy.matchesReviewed(to, BigInteger.ONE, "0x", to, BigInteger.TEN, "0x"),
        )
        assertEquals(
            false,
            TxFinalityPolicy.matchesReviewed(to, BigInteger.TEN, "0xa9059cbb", to, BigInteger.TEN, "0x"),
        )
        // An unavailable transaction record is unmatchable, not
        // a mismatch.
        assertNull(TxFinalityPolicy.matchesReviewed(null, BigInteger.TEN, "0x", to, BigInteger.TEN, "0x"))
        assertNull(TxFinalityPolicy.matchesReviewed(to, null, "0x", to, BigInteger.TEN, "0x"))
    }
}
