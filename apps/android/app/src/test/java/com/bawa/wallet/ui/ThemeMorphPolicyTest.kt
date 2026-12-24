package com.bawa.wallet.ui

import androidx.compose.animation.core.TweenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-8 (S23): the theme toggler's morph geometry
 * (ui/ThemeMorphPolicy.kt) and its Motion spec
 * (Motion.themeMorphSpec). The settled states are pinned
 * geometrically: at the sun the bite circle cannot touch
 * the disc (a whole disc plus full rays), at the moon it
 * must carve a crescent (overlap, but never a ring or a
 * full eclipse), and the travel between them is monotone.
 */
class ThemeMorphPolicyTest {

    @Test
    fun progressMapsLightToSunAndDarkToMoon() {
        assertEquals(0f, ThemeMorphPolicy.progress(effectiveDark = false), 0f)
        assertEquals(1f, ThemeMorphPolicy.progress(effectiveDark = true), 0f)
    }

    @Test
    fun sunEndpointShowsFullRaysAndAnUntouchedDisc() {
        assertEquals(1f, ThemeMorphPolicy.rayAlpha(0f), 0f)
        assertEquals(1f, ThemeMorphPolicy.rayLengthFraction(0f), 0f)
        // The bite centre sits farther out than the two
        // radii summed: the circles cannot overlap, so the
        // difference path is the whole disc.
        assertTrue(
            ThemeMorphPolicy.biteDistanceFraction(0f) >
                1f + ThemeMorphPolicy.BITE_RADIUS_FRACTION,
        )
    }

    @Test
    fun moonEndpointHidesRaysAndCarvesACrescent() {
        assertEquals(0f, ThemeMorphPolicy.rayAlpha(1f), 0f)
        assertEquals(0.5f, ThemeMorphPolicy.rayLengthFraction(1f), 0f)
        // Overlap (distance below the radii sum) but past
        // the radii difference: a crescent, never a ring
        // and never a full eclipse.
        val distance = ThemeMorphPolicy.biteDistanceFraction(1f)
        assertTrue(distance < 1f + ThemeMorphPolicy.BITE_RADIUS_FRACTION)
        assertTrue(
            distance >
                kotlin.math.abs(1f - ThemeMorphPolicy.BITE_RADIUS_FRACTION),
        )
    }

    @Test
    fun biteTravelsMonotonicallyFromSunToMoon() {
        val samples = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
            .map { ThemeMorphPolicy.biteDistanceFraction(it) }
        assertEquals(samples.sortedDescending(), samples)
        assertTrue(samples.first() > samples.last())
    }

    @Test
    fun outOfRangeProgressClampsToTheSettledStates() {
        assertEquals(0f, ThemeMorphPolicy.clampProgress(-0.5f), 0f)
        assertEquals(1f, ThemeMorphPolicy.clampProgress(1.5f), 0f)
        assertEquals(
            ThemeMorphPolicy.rayAlpha(0f),
            ThemeMorphPolicy.rayAlpha(-3f),
            0f,
        )
        assertEquals(
            ThemeMorphPolicy.biteOffsetXFraction(1f),
            ThemeMorphPolicy.biteOffsetXFraction(2f),
            0f,
        )
        assertEquals(
            ThemeMorphPolicy.biteOffsetYFraction(0f),
            ThemeMorphPolicy.biteOffsetYFraction(-1f),
            0f,
        )
    }

    @Test
    fun morphSpecRunsTheFeedbackTierAndSnapsAtReducedMotion() {
        val full = Motion.themeMorphSpec(1f)
        assertTrue(full is TweenSpec<Float>)
        assertEquals(Motion.FEEDBACK_MS, (full as TweenSpec<Float>).durationMillis)
        // Proportional at intermediate scales, and an
        // instant snap when animations are off — the
        // reduced-motion rule the task pins for the morph.
        assertEquals(75, Motion.themeMorphSpec(0.5f).durationMillis)
        assertEquals(0, Motion.themeMorphSpec(0f).durationMillis)
    }
}
