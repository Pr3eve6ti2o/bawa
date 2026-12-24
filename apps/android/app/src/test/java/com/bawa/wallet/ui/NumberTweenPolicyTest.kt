package com.bawa.wallet.ui

import com.bawa.wallet.data.PortfolioSnapshotPolicy
import com.bawa.wallet.ui.NumberTweenPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * V2: the animated-number decision. The tween is a display
 * nicety with honesty rules — it may only ever run between
 * two real values of the same figure, never from zero, never
 * while masked, never under reduced motion — and those rules
 * live in one pure function so they are pinned here, not
 * re-derived per screen.
 */
class NumberTweenPolicyTest {

    private fun bd(s: String) = BigDecimal(s)

    @Test
    fun numberTokenIsTheDesignTier() {
        // DESIGN.md's 400 ms hero/number tier, scoped to
        // figures by V1's reconciliation: longer than every
        // screen transition, and scaled like them.
        assertEquals(300, Motion.NUMBER_MS) // Step 4 ≤300 law
        assertTrue(Motion.NUMBER_MS >= Motion.OVERLAY_MS)
        assertEquals(300, Motion.effectiveMs(Motion.NUMBER_MS, 1f))
        assertEquals(150, Motion.effectiveMs(Motion.NUMBER_MS, 0.5f))
        assertEquals(0, Motion.effectiveMs(Motion.NUMBER_MS, 0f))
    }

    @Test
    fun firstValueSnaps() {
        // No previous real value: animating from zero would
        // fabricate a figure the app doesn't hold.
        assertEquals(
            Decision.SNAP,
            NumberTweenPolicy.decide(null, bd("100"), subjectChanged = false, masked = false, animatorScale = 1f),
        )
    }

    @Test
    fun maskedSnaps() {
        // S1: while balances are hidden there is no animation
        // and no value may leak through intermediate frames.
        assertEquals(
            Decision.SNAP,
            NumberTweenPolicy.decide(bd("100"), bd("200"), subjectChanged = false, masked = true, animatorScale = 1f),
        )
    }

    @Test
    fun reducedMotionSnaps() {
        // Animator scale 0 is the user turning animations off
        // system-wide — figures snap like navigation does.
        assertEquals(
            Decision.SNAP,
            NumberTweenPolicy.decide(bd("100"), bd("200"), subjectChanged = false, masked = false, animatorScale = 0f),
        )
    }

    @Test
    fun subjectChangeSnaps() {
        // A different account's total / a different asset's
        // price is a new figure, not a change in this one.
        assertEquals(
            Decision.SNAP,
            NumberTweenPolicy.decide(bd("100"), bd("200"), subjectChanged = true, masked = false, animatorScale = 1f),
        )
    }

    @Test
    fun unchangedValueSnaps() {
        assertEquals(
            Decision.SNAP,
            NumberTweenPolicy.decide(bd("100"), bd("100"), subjectChanged = false, masked = false, animatorScale = 1f),
        )
        // A pure scale difference (2.0 vs 2.00) is the same
        // figure — compareTo, not equals.
        assertEquals(
            Decision.SNAP,
            NumberTweenPolicy.decide(bd("2.0"), bd("2.00"), subjectChanged = false, masked = false, animatorScale = 1f),
        )
    }

    @Test
    fun realChangeTweens() {
        assertEquals(
            Decision.TWEEN,
            NumberTweenPolicy.decide(bd("100"), bd("200"), subjectChanged = false, masked = false, animatorScale = 1f),
        )
        // A decrease is a change too.
        assertEquals(
            Decision.TWEEN,
            NumberTweenPolicy.decide(bd("200"), bd("100"), subjectChanged = false, masked = false, animatorScale = 1f),
        )
        // Intermediate animator scales still tween (their
        // durations scale — Motion.effectiveMs, pinned above).
        assertEquals(
            Decision.TWEEN,
            NumberTweenPolicy.decide(bd("100"), bd("200"), subjectChanged = false, masked = false, animatorScale = 0.5f),
        )
    }

    @Test
    fun interpolateEndpointsAreExact() {
        val from = bd("2130.49")
        val to = bd("4275.00")
        assertEquals(0, NumberTweenPolicy.interpolate(from, to, 0f).compareTo(from))
        assertEquals(0, NumberTweenPolicy.interpolate(from, to, 1f).compareTo(to))
        // Out-of-range fractions clamp to the endpoints.
        assertEquals(0, NumberTweenPolicy.interpolate(from, to, -0.5f).compareTo(from))
        assertEquals(0, NumberTweenPolicy.interpolate(from, to, 1.5f).compareTo(to))
    }

    @Test
    fun interpolateMidpointStaysDecimalExact() {
        assertEquals(
            0,
            NumberTweenPolicy.interpolate(bd("100"), bd("200"), 0.5f).compareTo(bd("150")),
        )
        // Sub-unit precision survives: the arithmetic never
        // leaves BigDecimal, so a frame's value is a real
        // decimal between the two real endpoints.
        assertEquals(
            0,
            NumberTweenPolicy.interpolate(bd("0.000002"), bd("0.000004"), 0.5f)
                .compareTo(bd("0.000003")),
        )
        // And a wei-scale value (the raw-balance tweens) keeps
        // its integer midpoint.
        assertEquals(
            0,
            NumberTweenPolicy.interpolate(
                bd("1245000000000000000"), bd("2500000000000000000"), 0.5f,
            ).compareTo(bd("1872500000000000000")),
        )
    }

    @Test
    fun figureChangedNeedsARealPreviousFigure() {
        val before = PortfolioSnapshotPolicy.Figure(bd("130.49"), bd("6.52"))
        assertFalse(NumberTweenPolicy.figureChanged(null, before))
        assertFalse(
            NumberTweenPolicy.figureChanged(
                before,
                PortfolioSnapshotPolicy.Figure(bd("130.4900"), bd("6.520")),
            ),
        )
    }

    @Test
    fun figureChangedDetectsAbsolutePercentAndNullTransitions() {
        val before = PortfolioSnapshotPolicy.Figure(bd("130.49"), bd("6.52"))
        // Absolute moved.
        assertTrue(
            NumberTweenPolicy.figureChanged(
                before,
                PortfolioSnapshotPolicy.Figure(bd("-100.00"), bd("-5.00")),
            ),
        )
        // Only the percent moved (a new baseline can do that).
        assertTrue(
            NumberTweenPolicy.figureChanged(
                before,
                PortfolioSnapshotPolicy.Figure(bd("130.49"), bd("6.10")),
            ),
        )
        // Percent appearing / disappearing is a change.
        assertTrue(
            NumberTweenPolicy.figureChanged(
                PortfolioSnapshotPolicy.Figure(bd("10"), null),
                PortfolioSnapshotPolicy.Figure(bd("10"), bd("1.00")),
            ),
        )
        assertFalse(
            NumberTweenPolicy.figureChanged(
                PortfolioSnapshotPolicy.Figure(bd("10"), null),
                PortfolioSnapshotPolicy.Figure(bd("10.00"), null),
            ),
        )
    }
}
