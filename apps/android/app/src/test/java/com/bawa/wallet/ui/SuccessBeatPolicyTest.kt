package com.bawa.wallet.ui

import com.bawa.wallet.send.TxFinalityState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MK-1 (teardown move 3): the success chime's transition rule —
 * fire exactly once, at the moment the state BECOMES Confirmed;
 * never on PENDING, never on failure, never again while the
 * state merely stays Confirmed.
 */
class SuccessBeatPolicyTest {

    @Test
    fun firesOnTheConfirmedTransition() {
        assertTrue(SuccessBeatPolicy.shouldFire(null, TxFinalityState.CONFIRMED))
        assertTrue(SuccessBeatPolicy.shouldFire(TxFinalityState.SUBMITTING, TxFinalityState.CONFIRMED))
        assertTrue(SuccessBeatPolicy.shouldFire(TxFinalityState.PENDING, TxFinalityState.CONFIRMED))
        assertTrue(SuccessBeatPolicy.shouldFire(TxFinalityState.CHECKING_SUBMISSION, TxFinalityState.CONFIRMED))
        assertTrue(SuccessBeatPolicy.shouldFire(TxFinalityState.NOT_VERIFIED, TxFinalityState.CONFIRMED))
    }

    @Test
    fun neverFiresWhileStayingConfirmed() {
        assertFalse(SuccessBeatPolicy.shouldFire(TxFinalityState.CONFIRMED, TxFinalityState.CONFIRMED))
    }

    @Test
    fun neverFiresOnPendingOrFailure() {
        for (state in TxFinalityState.entries) {
            if (state == TxFinalityState.CONFIRMED) continue
            assertFalse("into $state", SuccessBeatPolicy.shouldFire(null, state))
            assertFalse("into $state", SuccessBeatPolicy.shouldFire(TxFinalityState.PENDING, state))
        }
        assertFalse(SuccessBeatPolicy.shouldFire(TxFinalityState.CONFIRMED, TxFinalityState.FAILED))
    }
}
