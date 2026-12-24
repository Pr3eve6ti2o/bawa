package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-1 (X1): the sliding segmented pill's decisions — where
 * the pill rests, and when it travels vs snaps. The component
 * (ui/SegmentedControl.kt) is a thin shell over these: the
 * pill targets the selected item's measured bounds, the
 * first placement always snaps (nothing travels in from the
 * track's edge on open), and reduced motion always snaps
 * (the COSS freeze — the pill rests on the active item).
 */
class SegmentedPillPolicyTest {

    private val bounds = mapOf(
        0 to SegmentedPillPolicy.PillRect(0f, 0f, 120f, 36f),
        1 to SegmentedPillPolicy.PillRect(124f, 0f, 140f, 36f),
    )

    @Test
    fun targetIsTheSelectedItemsMeasuredBounds() {
        assertEquals(bounds[0], SegmentedPillPolicy.target(bounds, 0))
        assertEquals(bounds[1], SegmentedPillPolicy.target(bounds, 1))
    }

    @Test
    fun targetIsNullBeforeTheSelectedItemIsMeasured() {
        assertNull(SegmentedPillPolicy.target(emptyMap(), 0))
        assertNull(SegmentedPillPolicy.target(bounds, 5))
    }

    @Test
    fun placementIsTheNaNSentinel() {
        assertFalse(SegmentedPillPolicy.isPlaced(Float.NaN))
        assertTrue(SegmentedPillPolicy.isPlaced(0f))
        assertTrue(SegmentedPillPolicy.isPlaced(124f))
    }

    @Test
    fun firstPlacementAlwaysSnaps() {
        assertEquals(
            SegmentedPillPolicy.Move.SNAP,
            SegmentedPillPolicy.move(placed = false, animatorScale = 1f),
        )
        assertEquals(
            SegmentedPillPolicy.Move.SNAP,
            SegmentedPillPolicy.move(placed = false, animatorScale = 0.5f),
        )
    }

    @Test
    fun reducedMotionAlwaysSnaps() {
        assertEquals(
            SegmentedPillPolicy.Move.SNAP,
            SegmentedPillPolicy.move(placed = true, animatorScale = 0f),
        )
    }

    @Test
    fun placedWithMotionTravels() {
        assertEquals(
            SegmentedPillPolicy.Move.TRAVEL,
            SegmentedPillPolicy.move(placed = true, animatorScale = 1f),
        )
        assertEquals(
            SegmentedPillPolicy.Move.TRAVEL,
            SegmentedPillPolicy.move(placed = true, animatorScale = 0.5f),
        )
        assertEquals(
            SegmentedPillPolicy.Move.TRAVEL,
            SegmentedPillPolicy.move(placed = true, animatorScale = 2f),
        )
    }
}
