package com.bawa.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V7: the skeleton kit's pure decisions. The pulse period was
 * pinned to the Phase-3 800 ms until G8 moved it to the
 * prescribed 1,200 ms (GPT-06 §6 — both design-system calls
 * landed on it); the alpha band is still the Phase-3 band.
 * The show/don't-show truth table pins the kit's core rule: a
 * skeleton appears only while genuinely loading, never over
 * data, never over an error.
 */
class SkeletonPolicyTest {

    @Test
    fun pulseConstantsAreThePhase3Values() {
        assertEquals(1200, SkeletonPolicy.BASE_PULSE_MS)
        assertEquals(0.55f, SkeletonPolicy.ALPHA_MIN, 0.001f)
        assertEquals(0.75f, SkeletonPolicy.ALPHA_MAX, 0.001f)
        // The reduced-motion still alpha sits inside the pulse
        // range — a static block reads as the same surface,
        // paused, not as a different element.
        assertTrue(SkeletonPolicy.STATIC_ALPHA > SkeletonPolicy.ALPHA_MIN)
        assertTrue(SkeletonPolicy.STATIC_ALPHA < SkeletonPolicy.ALPHA_MAX)
    }

    @Test
    fun pulseDurationScalesWithTheAnimatorScale() {
        assertEquals(1200, SkeletonPolicy.pulseDurationMs(1f))
        assertEquals(600, SkeletonPolicy.pulseDurationMs(0.5f))
        assertEquals(2400, SkeletonPolicy.pulseDurationMs(2f))
    }

    @Test
    fun pulseDurationIsNullWhenReduced() {
        // Scale 0 = the user turned animations off system-wide:
        // no period at all — the blocks render static.
        assertNull(SkeletonPolicy.pulseDurationMs(0f))
        assertNull(SkeletonPolicy.pulseDurationMs(-1f))
    }

    @Test
    fun skeletonShowsOnlyWhileLoadingWithNoDataAndNoFailure() {
        // The one true case.
        assertTrue(SkeletonPolicy.shouldShowSkeleton(loading = true, hasData = false, failed = false))
        // Data on screen: the skeleton never covers real figures.
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = true, hasData = true, failed = false))
        // Failed: the error copy shows, not an eternal skeleton.
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = true, hasData = false, failed = true))
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = true, hasData = true, failed = true))
        // Not loading: empty and loaded states are the surfaces' own.
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = false, hasData = false, failed = false))
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = false, hasData = true, failed = false))
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = false, hasData = false, failed = true))
        assertFalse(SkeletonPolicy.shouldShowSkeleton(loading = false, hasData = true, failed = true))
    }
}
