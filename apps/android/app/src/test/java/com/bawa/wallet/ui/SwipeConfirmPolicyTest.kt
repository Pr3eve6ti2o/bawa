package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * VU6: the swipe-to-confirm threshold contract (Bawa's
 * override, 4 Dec 2026). The pinned rules: completion needs
 * >= 90% of the thumb's travel — anything less springs back
 * and executes nothing; progress is clamped to [0, 1]; an
 * unmeasured track (zero or negative travel) can never
 * complete. The armed/disarmed behaviour itself is not policy
 * — at every call site the swipe reads the same enablement
 * value as the verb CTA — and is covered by the instrumented
 * VU6SwipeConfirmTest.
 */
class SwipeConfirmPolicyTest {

    @Test
    fun thresholdIsNinetyPercent() {
        assertTrue(SwipeConfirmPolicy.COMPLETION_FRACTION >= 0.90f)
        assertEquals(0.90f, SwipeConfirmPolicy.COMPLETION_FRACTION, 0.0f)
    }

    @Test
    fun progressScalesAndClamps() {
        assertEquals(0f, SwipeConfirmPolicy.progress(0f, 200f), 0.0f)
        assertEquals(0.5f, SwipeConfirmPolicy.progress(100f, 200f), 0.0f)
        assertEquals(1f, SwipeConfirmPolicy.progress(200f, 200f), 0.0f)
        // Overshoot clamps: a drag past the end is still 1.
        assertEquals(1f, SwipeConfirmPolicy.progress(260f, 200f), 0.0f)
        // A backwards drag is 0, never negative.
        assertEquals(0f, SwipeConfirmPolicy.progress(-40f, 200f), 0.0f)
    }

    @Test
    fun unmeasuredTrackNeverProgresses() {
        assertEquals(0f, SwipeConfirmPolicy.progress(100f, 0f), 0.0f)
        assertEquals(0f, SwipeConfirmPolicy.progress(100f, -10f), 0.0f)
        assertFalse(SwipeConfirmPolicy.completes(SwipeConfirmPolicy.progress(100f, 0f)))
    }

    @Test
    fun completionBoundaryIsExact() {
        assertFalse(SwipeConfirmPolicy.completes(0f))
        assertFalse(SwipeConfirmPolicy.completes(0.5f))
        assertFalse(SwipeConfirmPolicy.completes(0.899f))
        assertTrue(SwipeConfirmPolicy.completes(0.90f))
        assertTrue(SwipeConfirmPolicy.completes(0.95f))
        assertTrue(SwipeConfirmPolicy.completes(1f))
    }

    @Test
    fun snapTargetFollowsTheThreshold() {
        assertEquals(0f, SwipeConfirmPolicy.snapTarget(0f), 0.0f)
        assertEquals(0f, SwipeConfirmPolicy.snapTarget(0.899f), 0.0f)
        assertEquals(1f, SwipeConfirmPolicy.snapTarget(0.90f), 0.0f)
        assertEquals(1f, SwipeConfirmPolicy.snapTarget(1f), 0.0f)
    }

    @Test
    fun realisticDragsDecideCorrectly() {
        // A 308 px travel (360 dp track, 52 dp thumb at mdpi):
        // 40% is an accidental brush — no completion.
        assertFalse(
            SwipeConfirmPolicy.completes(SwipeConfirmPolicy.progress(123f, 308f)),
        )
        // 92% is a deliberate full swipe — completion.
        assertTrue(
            SwipeConfirmPolicy.completes(SwipeConfirmPolicy.progress(284f, 308f)),
        )
    }
}
