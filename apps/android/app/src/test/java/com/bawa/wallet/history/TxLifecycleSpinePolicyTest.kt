package com.bawa.wallet.history

import com.bawa.wallet.history.TxLifecycleSpinePolicy.Step
import com.bawa.wallet.history.TxLifecycleSpinePolicy.StepState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DS-6 (mapping S14): the lifecycle spine's state mapping.
 * Under test: the spine is a pure presentation of the
 * detail's existing finality outputs — the recorded status
 * and pending flag, under the feed's own status rule
 * (pending / "ok" / mined-and-failed, blank claiming
 * nothing). A pending item sits at Pending; an "ok" item
 * has walked the whole spine; a failed item terminates at
 * Failed and never shows a Confirmed step; pending
 * dominates, whatever the recorded status says.
 */
class TxLifecycleSpinePolicyTest {

    @Test
    fun pendingSitsAtPending() {
        assertEquals(
            listOf(
                Step("Broadcast", StepState.DONE),
                Step("Pending", StepState.CURRENT),
                Step("Confirmed", StepState.UPCOMING),
            ),
            TxLifecycleSpinePolicy.steps(pending = true, status = ""),
        )
    }

    @Test
    fun pendingDominatesARecordedStatus() {
        assertEquals(
            StepState.CURRENT,
            TxLifecycleSpinePolicy.steps(pending = true, status = "ok")[1].state,
        )
    }

    @Test
    fun confirmedWalksTheWholeSpine() {
        assertEquals(
            listOf(
                Step("Broadcast", StepState.DONE),
                Step("Pending", StepState.DONE),
                Step("Confirmed", StepState.DONE),
            ),
            TxLifecycleSpinePolicy.steps(pending = false, status = "ok"),
        )
    }

    @Test
    fun blankAndUppercaseStatusesReadAsOk() {
        assertEquals(
            TxLifecycleSpinePolicy.steps(pending = false, status = "ok"),
            TxLifecycleSpinePolicy.steps(pending = false, status = ""),
        )
        assertEquals(
            TxLifecycleSpinePolicy.steps(pending = false, status = "ok"),
            TxLifecycleSpinePolicy.steps(pending = false, status = "OK"),
        )
    }

    @Test
    fun failedTerminatesAtFailed() {
        assertEquals(
            listOf(
                Step("Broadcast", StepState.DONE),
                Step("Failed", StepState.FAILED),
            ),
            TxLifecycleSpinePolicy.steps(pending = false, status = "error"),
        )
    }
}
