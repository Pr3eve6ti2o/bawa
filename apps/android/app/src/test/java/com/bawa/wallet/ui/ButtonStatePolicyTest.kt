package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-4 (X4): the house button-state decisions — which
 * phase a button's content presents (working outranks
 * settled outranks rest), when the spinner shows, the
 * two labels' alphas per phase, the width-preservation
 * invariant (content mounted in every phase — the COSS
 * rule), and the crossfade's duration on the motion
 * contract. The kit itself (ui/ButtonStates.kt) is a
 * thin shell over these.
 */
class ButtonStatePolicyTest {

    // -- The phase decision --

    @Test
    fun workingOutranksSettled() {
        assertEquals(
            ButtonStatePolicy.Phase.WORKING,
            ButtonStatePolicy.phase(working = true, settled = true),
        )
    }

    @Test
    fun settledWhenNotWorking() {
        assertEquals(
            ButtonStatePolicy.Phase.DONE,
            ButtonStatePolicy.phase(working = false, settled = true),
        )
    }

    @Test
    fun idleAtRest() {
        assertEquals(
            ButtonStatePolicy.Phase.IDLE,
            ButtonStatePolicy.phase(working = false, settled = false),
        )
    }

    // -- The spinner --

    @Test
    fun spinnerOnlyWhileWorking() {
        assertTrue(ButtonStatePolicy.spinnerVisible(ButtonStatePolicy.Phase.WORKING))
        assertFalse(ButtonStatePolicy.spinnerVisible(ButtonStatePolicy.Phase.IDLE))
        assertFalse(ButtonStatePolicy.spinnerVisible(ButtonStatePolicy.Phase.DONE))
    }

    @Test
    fun spinnerSizeIsTheRecordedSize() {
        // The hero spinner's 20 dp (Portfolio's V4 refresh
        // indicator) — the one spinner size the app already
        // ships inside a header, adopted for the button.
        assertEquals(20, ButtonStatePolicy.SPINNER_DP)
    }

    // -- The labels' alphas --

    @Test
    fun idleAlphaFullOnlyAtRest() {
        assertEquals(1f, ButtonStatePolicy.idleAlpha(ButtonStatePolicy.Phase.IDLE), 0f)
        assertEquals(0f, ButtonStatePolicy.idleAlpha(ButtonStatePolicy.Phase.WORKING), 0f)
        assertEquals(0f, ButtonStatePolicy.idleAlpha(ButtonStatePolicy.Phase.DONE), 0f)
    }

    @Test
    fun settleAlphaFullOnlyWhenDone() {
        assertEquals(0f, ButtonStatePolicy.settleAlpha(ButtonStatePolicy.Phase.IDLE), 0f)
        assertEquals(0f, ButtonStatePolicy.settleAlpha(ButtonStatePolicy.Phase.WORKING), 0f)
        assertEquals(1f, ButtonStatePolicy.settleAlpha(ButtonStatePolicy.Phase.DONE), 0f)
    }

    @Test
    fun exactlyOneLabelFullAlphaOutsideWorking() {
        // At rest and in the settle exactly one label is
        // fully visible; while working neither is (the
        // spinner holds the box) — the crossfade's three
        // resting points.
        for (phase in ButtonStatePolicy.Phase.values()) {
            val sum = ButtonStatePolicy.idleAlpha(phase) + ButtonStatePolicy.settleAlpha(phase)
            if (phase == ButtonStatePolicy.Phase.WORKING) {
                assertEquals(0f, sum, 0f)
            } else {
                assertEquals(1f, sum, 0f)
            }
        }
    }

    // -- The width invariant (COSS: content stays mounted) --

    @Test
    fun labelsAreFadedNeverUnmounted() {
        // DL-232: the keep-mounted invariant lives in the
        // alpha structure — in every phase the two labels'
        // alphas are the mounted pair (one may be invisible,
        // neither is removed), and the spinner overlays only
        // while working.
        assertEquals(1f, ButtonStatePolicy.idleAlpha(ButtonStatePolicy.Phase.IDLE), 0f)
        assertEquals(0f, ButtonStatePolicy.settleAlpha(ButtonStatePolicy.Phase.IDLE), 0f)
        assertEquals(0f, ButtonStatePolicy.idleAlpha(ButtonStatePolicy.Phase.WORKING), 0f)
        assertEquals(0f, ButtonStatePolicy.settleAlpha(ButtonStatePolicy.Phase.WORKING), 0f)
        assertTrue(ButtonStatePolicy.spinnerVisible(ButtonStatePolicy.Phase.WORKING))
        assertEquals(0f, ButtonStatePolicy.idleAlpha(ButtonStatePolicy.Phase.DONE), 0f)
        assertEquals(1f, ButtonStatePolicy.settleAlpha(ButtonStatePolicy.Phase.DONE), 0f)
    }

    // -- The crossfade on the motion contract --

    @Test
    fun fadeMsIsTheFeedbackTierAtFullScale() {
        assertEquals(Motion.FEEDBACK_MS, ButtonStatePolicy.fadeMs(1f))
        assertEquals(150, ButtonStatePolicy.fadeMs(1f))
    }

    @Test
    fun fadeMsScalesProportionally() {
        assertEquals(75, ButtonStatePolicy.fadeMs(0.5f))
        assertEquals(300, ButtonStatePolicy.fadeMs(2f))
    }

    @Test
    fun fadeMsSnapsUnderReducedMotion() {
        assertEquals(0, ButtonStatePolicy.fadeMs(0f))
    }

    @Test
    fun buttonStateSpecMatchesThePolicy() {
        // The spec Motion hands the kit is the policy's
        // duration on the ease-in-out curve (a state change
        // between peers, the DS-1/DS-3 shape).
        for (scale in listOf(0f, 0.5f, 1f, 2f)) {
            val spec = Motion.buttonStateSpec(scale)
            assertEquals(ButtonStatePolicy.fadeMs(scale), spec.durationMillis)
            assertEquals(Motion.EaseInOut, spec.easing)
        }
    }
}
