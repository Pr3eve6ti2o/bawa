package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-5: the brand-moment policies — the Welcome
 * word-stagger's cadence, the Unlock backlight's strength,
 * the Home hero grain's deterministic field, the Scan
 * latch ring's shape and the Receive border beam's
 * geometry (ui/BrandMotion.kt). The treatments themselves
 * are pixels; every decision they make lives in these
 * policies and is pinned here.
 */
class BrandMotionPolicyTest {

    // ---- WordStaggerPolicy (MAPPING S1) ----

    @Test
    fun wordFadeRunsTheContentTierAtTheHouseStaggerStep() {
        assertEquals(Motion.CONTENT_MS, WordStaggerPolicy.WORD_MS)
        assertEquals(200, WordStaggerPolicy.WORD_MS)
        assertEquals(40, WordStaggerPolicy.STAGGER_STEP_MS)
    }

    @Test
    fun staggerDelayGrowsWordByWord() {
        assertEquals(0, WordStaggerPolicy.delayMs(0))
        assertEquals(40, WordStaggerPolicy.delayMs(1))
        assertEquals(80, WordStaggerPolicy.delayMs(2))
        assertEquals(80, WordStaggerPolicy.delayMs(13)) // Step 4 cap
        assertEquals(0, WordStaggerPolicy.delayMs(-3))
    }

    @Test
    fun totalDurationCoversTheLastWordsOwnFade() {
        assertEquals(0, WordStaggerPolicy.totalMs(0))
        assertEquals(200, WordStaggerPolicy.totalMs(1))
        // The headline: two words, the second starting at
        // 40 ms and fading for its own 250.
        assertEquals(240, WordStaggerPolicy.totalMs(2))
        // The supporting line: fourteen words.
        assertEquals(280, WordStaggerPolicy.totalMs(14)) // ≤300 law
    }

    @Test
    fun wordProgressClampsOutsideItsWindow() {
        // Before the window: nothing yet.
        assertEquals(0f, WordStaggerPolicy.progressAt(0f, 1), 0f)
        assertEquals(0f, WordStaggerPolicy.progressAt(39f, 1), 0f)
        // Mid-window for word 1 (starts 40, runs 250): half.
        assertEquals(0.625f, WordStaggerPolicy.progressAt(165f, 1), 0f)
        // After the window: fully in, and stays there.
        assertEquals(1f, WordStaggerPolicy.progressAt(240f, 1), 0f)
        assertEquals(1f, WordStaggerPolicy.progressAt(5000f, 1), 0f)
        // Word 0 starts immediately.
        assertEquals(0f, WordStaggerPolicy.progressAt(0f, 0), 0f)
        assertEquals(1f, WordStaggerPolicy.progressAt(200f, 0), 0f)
    }

    @Test
    fun wordSplitKeepsTheShippedStringsWhole() {
        assertEquals(
            listOf("Bawa", "wallet"),
            WordStaggerPolicy.wordsOf("Bawa wallet"),
        )
        assertEquals(14, WordStaggerPolicy.wordsOf(
            "Self-custody wallet for Ethereum, Bitcoin, Solana and more. " +
                "Your keys never leave this device.",
        ).size)
        assertTrue(WordStaggerPolicy.wordsOf("").isEmpty())
    }

    @Test
    fun staggerNeverRunsUnderReducedMotion() {
        assertFalse(WordStaggerPolicy.shouldAnimate(0f))
        assertTrue(WordStaggerPolicy.shouldAnimate(1f))
        assertTrue(WordStaggerPolicy.shouldAnimate(0.5f))
    }

    // ---- BacklightPolicy (MAPPING S6) ----

    @Test
    fun backlightFadeRunsTheContentTier() {
        assertEquals(Motion.CONTENT_MS, BacklightPolicy.FADE_MS)
        assertEquals(200, BacklightPolicy.FADE_MS)
        assertEquals(120, BacklightPolicy.HALO_RADIUS_DP)
    }

    @Test
    fun haloAlphaPeaksAtTheSubtleCap() {
        assertEquals(0f, BacklightPolicy.haloAlpha(0f), 0f)
        assertEquals(0.15f, BacklightPolicy.haloAlpha(0.5f), 0.000001f)
        assertEquals(0.30f, BacklightPolicy.haloAlpha(1f), 0f)
        // Clamped both ways: the halo never exceeds its cap
        // and never goes negative.
        assertEquals(0.30f, BacklightPolicy.haloAlpha(2f), 0f)
        assertEquals(0f, BacklightPolicy.haloAlpha(-1f), 0f)
    }

    @Test
    fun backlightRestsLitUnderReducedMotion() {
        // The fade is what reduced motion removes — the
        // policy's animate decision is false, and the
        // composable rests the halo at full alpha.
        assertFalse(BacklightPolicy.shouldAnimate(0f))
        assertTrue(BacklightPolicy.shouldAnimate(1f))
    }

    // ---- GrainPolicy (MAPPING S7) ----

    @Test
    fun grainFieldIsDeterministicAndFullSize() {
        val first = GrainPolicy.points()
        val second = GrainPolicy.points()
        assertEquals(GrainPolicy.POINT_COUNT, first.size)
        assertEquals(1200, GrainPolicy.POINT_COUNT)
        assertEquals(first, second)
    }

    @Test
    fun grainPointsStayInsideTheUnitSquare() {
        for (point in GrainPolicy.points()) {
            assertTrue(point.x >= 0f && point.x < 1f)
            assertTrue(point.y >= 0f && point.y < 1f)
        }
    }

    @Test
    fun grainFirstPointsArePinnedToTheGenerator() {
        // The generator's first draws, pinned as exact
        // twenty-four-bit fractions: if the seed, the
        // multiplier or the draw order ever moves, the
        // hero's texture changes — and this test says so.
        val points = GrainPolicy.points()
        assertEquals(1282656f, points[0].x * 16777216f, 0f)
        assertEquals(61525f, points[0].y * 16777216f, 0f)
        assertFalse(points[0].light)
        assertEquals(14570256f, points[1].x * 16777216f, 0f)
        assertEquals(8369933f, points[1].y * 16777216f, 0f)
        assertFalse(points[1].light)
    }

    @Test
    fun grainLightMixIsPinned() {
        // A texture, not a pattern: the light/dark split of
        // the pinned field, counted exactly.
        assertEquals(577, GrainPolicy.points().count { it.light })
        assertEquals(0.05f, GrainPolicy.ALPHA, 0f)
    }

    // ---- ScanRipplePolicy (MAPPING S12) ----

    @Test
    fun rippleRunsTheFeedbackTier() {
        assertEquals(Motion.FEEDBACK_MS, ScanRipplePolicy.DURATION_MS)
        assertEquals(150, ScanRipplePolicy.DURATION_MS)
    }

    @Test
    fun rippleExpandsAsItFades() {
        assertEquals(0f, ScanRipplePolicy.radiusFraction(0f), 0f)
        assertEquals(0.5f, ScanRipplePolicy.radiusFraction(0.5f), 0f)
        assertEquals(1f, ScanRipplePolicy.radiusFraction(1f), 0f)
        assertEquals(1f, ScanRipplePolicy.radiusFraction(2f), 0f)
        assertEquals(1f, ScanRipplePolicy.alpha(0f), 0f)
        assertEquals(0.75f, ScanRipplePolicy.alpha(0.25f), 0f)
        assertEquals(0f, ScanRipplePolicy.alpha(1f), 0f)
        assertEquals(0f, ScanRipplePolicy.alpha(2f), 0f)
    }

    @Test
    fun rippleNeverFiresUnderReducedMotion() {
        assertFalse(ScanRipplePolicy.shouldRipple(0f))
        assertTrue(ScanRipplePolicy.shouldRipple(1f))
    }

    // ---- BorderBeamPolicy (MAPPING S11) ----

    @Test
    fun beamLoopIsTheMagicDefault() {
        assertEquals(6000, BorderBeamPolicy.LOOP_MS)
        assertEquals(0.18f, BorderBeamPolicy.SEGMENT_FRACTION, 0f)
    }

    @Test
    fun beamWindowAtRestStartsAtTheOrigin() {
        val windows = BorderBeamPolicy.segmentWindows(0f, 1000f)
        assertEquals(1, windows.size)
        assertEquals(0f, windows[0].first, 0.01f)
        assertEquals(180f, windows[0].second, 0.01f)
    }

    @Test
    fun beamWindowTravelsWithProgress() {
        val windows = BorderBeamPolicy.segmentWindows(0.5f, 1000f)
        assertEquals(1, windows.size)
        assertEquals(500f, windows[0].first, 0.01f)
        assertEquals(680f, windows[0].second, 0.01f)
    }

    @Test
    fun beamWindowWrapsPastThePerimeterEnd() {
        val windows = BorderBeamPolicy.segmentWindows(0.95f, 1000f)
        assertEquals(2, windows.size)
        assertEquals(950f, windows[0].first, 0.01f)
        assertEquals(1000f, windows[0].second, 0.01f)
        assertEquals(0f, windows[1].first, 0.01f)
        assertEquals(130f, windows[1].second, 0.01f)
    }

    @Test
    fun beamWindowRejectsAnEmptyPerimeter() {
        assertTrue(BorderBeamPolicy.segmentWindows(0.5f, 0f).isEmpty())
        assertTrue(BorderBeamPolicy.segmentWindows(0.5f, -10f).isEmpty())
    }

    @Test
    fun beamNeverTravelsUnderReducedMotion() {
        assertFalse(BorderBeamPolicy.shouldBeam(0f))
        assertTrue(BorderBeamPolicy.shouldBeam(1f))
        assertTrue(BorderBeamPolicy.shouldBeam(2f))
    }

    // ---- BeamCalmPolicy (DEEP POLISH / PR-D) ----

    @Test
    fun calmGateRestsAfterThirtyIdleSeconds() {
        assertEquals(30_000L, BeamCalmPolicy.IDLE_MS)
        assertTrue(BeamCalmPolicy.shouldBeam(focused = true, idleMillis = 0L, animatorScale = 1f))
        assertTrue(BeamCalmPolicy.shouldBeam(focused = true, idleMillis = 29_999L, animatorScale = 1f))
        assertFalse(BeamCalmPolicy.shouldBeam(focused = true, idleMillis = 30_000L, animatorScale = 1f))
        assertFalse(BeamCalmPolicy.shouldBeam(focused = true, idleMillis = 120_000L, animatorScale = 1f))
    }

    @Test
    fun calmGateNeedsFocusAndMotion() {
        // Unfocused never beams, however fresh the interaction.
        assertFalse(BeamCalmPolicy.shouldBeam(focused = false, idleMillis = 0L, animatorScale = 1f))
        // Reduced motion never beams, however focused and fresh.
        assertFalse(BeamCalmPolicy.shouldBeam(focused = true, idleMillis = 0L, animatorScale = 0f))
    }

    @Test
    fun calmGateTreatsClockSkewAsFresh() {
        // A negative idle (clock edge) counts as just-interacted.
        assertTrue(BeamCalmPolicy.shouldBeam(focused = true, idleMillis = -500L, animatorScale = 1f))
    }
}
