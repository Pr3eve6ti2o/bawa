package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DS-7 (S13): the Activity row's long-press menu — the
 * item matrix (ui/ActivityMenuPolicy.kt). The menu
 * consolidates only actions that already exist: the
 * detail's copy and explorer (the explorer withheld from
 * a suspect entry, the detail's own G18 discipline) and
 * the pending row's inline replacement pair.
 */
class ActivityMenuPolicyTest {

    private val copy = ActivityMenuPolicy.Item.COPY_HASH
    private val explorer = ActivityMenuPolicy.Item.VIEW_ON_EXPLORER
    private val speedUp = ActivityMenuPolicy.Item.SPEED_UP
    private val cancel = ActivityMenuPolicy.Item.ATTEMPT_CANCEL

    @Test
    fun settledRowWithExplorerGetsCopyAndExplorer() {
        assertEquals(
            listOf(copy, explorer),
            ActivityMenuPolicy.items(
                pending = false, suspect = false, hasExplorer = true,
                hasSpeedUp = false, hasAttemptCancel = false,
            ),
        )
    }

    @Test
    fun suspectRowLosesTheExplorerItem() {
        assertEquals(
            listOf(copy),
            ActivityMenuPolicy.items(
                pending = false, suspect = true, hasExplorer = true,
                hasSpeedUp = false, hasAttemptCancel = false,
            ),
        )
    }

    @Test
    fun chainWithoutExplorerLosesTheExplorerItem() {
        assertEquals(
            listOf(copy),
            ActivityMenuPolicy.items(
                pending = false, suspect = false, hasExplorer = false,
                hasSpeedUp = false, hasAttemptCancel = false,
            ),
        )
    }

    @Test
    fun pendingRowGetsBothReplacementItemsInOrder() {
        assertEquals(
            listOf(copy, explorer, speedUp, cancel),
            ActivityMenuPolicy.items(
                pending = true, suspect = false, hasExplorer = true,
                hasSpeedUp = true, hasAttemptCancel = true,
            ),
        )
    }

    @Test
    fun pendingRowWithoutCallbacksGetsNoReplacementItems() {
        assertEquals(
            listOf(copy, explorer),
            ActivityMenuPolicy.items(
                pending = true, suspect = false, hasExplorer = true,
                hasSpeedUp = false, hasAttemptCancel = false,
            ),
        )
    }

    @Test
    fun settledRowNeverGetsReplacementItems() {
        // Even if a host passed the callbacks, a settled row
        // cannot be offered a replacement it cannot perform.
        assertEquals(
            listOf(copy, explorer),
            ActivityMenuPolicy.items(
                pending = false, suspect = false, hasExplorer = true,
                hasSpeedUp = true, hasAttemptCancel = true,
            ),
        )
    }

    @Test
    fun partialReplacementPairKeepsItsHalf() {
        assertEquals(
            listOf(copy, explorer, speedUp),
            ActivityMenuPolicy.items(
                pending = true, suspect = false, hasExplorer = true,
                hasSpeedUp = true, hasAttemptCancel = false,
            ),
        )
    }
}
