package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V1: the motion tokens and the reduced-motion decision. The
 * token values are the wave-4 audit's spec (WAVE4-UIUX.md §V1);
 * pinning them here means a timing change is a deliberate edit
 * to this test, never an accident in a screen.
 */
class MotionTest {

    @Test
    fun tokenValuesMatchTheAuditSpec() {
        assertEquals(150, Motion.FEEDBACK_MS)
        assertEquals(200, Motion.CONTENT_MS) // Step 4: every transition ≤300
        assertEquals(300, Motion.OVERLAY_MS)
        assertEquals(150, Motion.EXIT_MS)
    }

    @Test
    fun sheetTierSitsBelowTheOverlayTier() {
        // G8 (GPT-06 §6): bottom sheets get their own 300 ms
        // shared-axis tier — quicker than a full overlay.
        assertEquals(250, Motion.OVERLAY_SHEET_MS)
        assertTrue(Motion.OVERLAY_SHEET_MS < Motion.OVERLAY_MS)
        assertTrue(Motion.OVERLAY_SHEET_MS > Motion.CONTENT_MS)
    }

    @Test
    fun exitsAreFasterThanEveryEntrance() {
        // The invariant the whole system rests on: leaving a
        // screen is always quicker than arriving at one.
        assertTrue(Motion.EXIT_MS < Motion.CONTENT_MS)
        assertTrue(Motion.EXIT_MS < Motion.OVERLAY_MS)
        // And the ordering of the entrance tiers themselves.
        assertTrue(Motion.FEEDBACK_MS < Motion.CONTENT_MS)
        assertTrue(Motion.CONTENT_MS < Motion.OVERLAY_MS)
    }

    @Test
    fun scaleZeroIsReducedMotion() {
        // Settings.Global.ANIMATOR_DURATION_SCALE == 0 is the
        // user turning animations off system-wide.
        assertTrue(Motion.isReduced(0f))
        assertEquals(0, Motion.effectiveMs(Motion.FEEDBACK_MS, 0f))
        assertEquals(0, Motion.effectiveMs(Motion.CONTENT_MS, 0f))
        assertEquals(0, Motion.effectiveMs(Motion.OVERLAY_MS, 0f))
        assertEquals(0, Motion.effectiveMs(Motion.EXIT_MS, 0f))
    }

    @Test
    fun scaleOneIsFullMotion() {
        assertFalse(Motion.isReduced(1f))
        assertEquals(Motion.FEEDBACK_MS, Motion.effectiveMs(Motion.FEEDBACK_MS, 1f))
        assertEquals(Motion.CONTENT_MS, Motion.effectiveMs(Motion.CONTENT_MS, 1f))
        assertEquals(Motion.OVERLAY_MS, Motion.effectiveMs(Motion.OVERLAY_MS, 1f))
        assertEquals(Motion.EXIT_MS, Motion.effectiveMs(Motion.EXIT_MS, 1f))
    }

    @Test
    fun segmentTokenIsTheCossSpec() {
        // DS-1 (X1): COSS's Segmented Control travels its
        // indicator over 200 ms ease-in-out (coss-CATALOGUE
        // §A); the pill spec scales with the animator scale
        // like every tween here, and reduced motion is a
        // zero-duration rest on the active segment.
        assertEquals(200, Motion.SEGMENT_MS)
        assertEquals(200, Motion.segmentPillSpec(1f).durationMillis)
        assertEquals(100, Motion.segmentPillSpec(0.5f).durationMillis)
        assertEquals(0, Motion.segmentPillSpec(0f).durationMillis)
        assertEquals(Motion.EaseInOut, Motion.segmentPillSpec(1f).easing)
    }

    @Test
    fun easeInOutIsTheSymmetricCssCurve() {
        // cubic-bezier(0.42, 0, 0.58, 1): endpoints exact and
        // the midpoint is 0.5 by the curve's symmetry — the
        // pill spends as long leaving as arriving.
        assertEquals(0f, Motion.EaseInOut.transform(0f), 0.001f)
        assertEquals(0.5f, Motion.EaseInOut.transform(0.5f), 0.001f)
        assertEquals(1f, Motion.EaseInOut.transform(1f), 0.001f)
    }

    @Test
    fun numberSpringIsCriticallyDamped() {
        // DS-1 (X2): dampingRatio exactly 1.0 at every scale —
        // the approach is monotonic, so an interpolated figure
        // never passes its real target (the no-overshoot rule
        // the spring was adopted under).
        assertEquals(1.0f, Motion.numberSpring(1f).dampingRatio, 0.0f)
        assertEquals(1.0f, Motion.numberSpring(0.5f).dampingRatio, 0.0f)
        assertEquals(1.0f, Motion.numberSpring(2f).dampingRatio, 0.0f)
    }

    @Test
    fun numberSpringStiffnessScalesWithAnimatorScale() {
        // Stiffness scales as 1/scale² (ω as 1/scale), so the
        // settle time scales proportionally with the user's
        // animator setting; a non-positive scale (which the
        // policy layer snaps before ever reaching the spring)
        // defensively falls back to the 1× stiffness.
        assertEquals(Motion.NUMBER_SPRING_STIFFNESS, Motion.numberSpring(1f).stiffness, 0.0f)
        assertEquals(Motion.NUMBER_SPRING_STIFFNESS / 4f, Motion.numberSpring(2f).stiffness, 0.0f)
        assertEquals(Motion.NUMBER_SPRING_STIFFNESS * 4f, Motion.numberSpring(0.5f).stiffness, 0.0f)
        assertEquals(Motion.NUMBER_SPRING_STIFFNESS, Motion.numberSpring(0f).stiffness, 0.0f)
    }

    @Test
    fun intermediateScalesScaleDurationsProportionally() {
        // 0.5× / 2× are real values of the system setting (the
        // developer-options animator scale). They are not
        // reduced motion — the durations scale with them.
        assertFalse(Motion.isReduced(0.5f))
        assertFalse(Motion.isReduced(2f))
        assertEquals(100, Motion.effectiveMs(Motion.CONTENT_MS, 0.5f))
        assertEquals(75, Motion.effectiveMs(Motion.EXIT_MS, 0.5f))
        assertEquals(600, Motion.effectiveMs(Motion.OVERLAY_MS, 2f))
        // The exit < entrance invariant survives scaling.
        assertTrue(
            Motion.effectiveMs(Motion.EXIT_MS, 0.5f) <
                Motion.effectiveMs(Motion.CONTENT_MS, 0.5f),
        )
        assertTrue(
            Motion.effectiveMs(Motion.EXIT_MS, 2f) <
                Motion.effectiveMs(Motion.OVERLAY_MS, 2f),
        )
    }
}
