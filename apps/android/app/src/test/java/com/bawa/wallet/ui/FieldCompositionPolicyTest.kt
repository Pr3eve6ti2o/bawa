package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DS-3 (X6): the house field's decisions — which content
 * occupies the supporting slot under a field (the COSS
 * Field composition: error and description share one
 * slot, so an error's arrival displaces nothing), which
 * chrome emphasis the field's colours answer to, and the
 * focus treatment's duration. The field itself
 * (ui/FieldComposition.kt) is a thin shell over these.
 */
class FieldCompositionPolicyTest {

    // -- The supporting slot (COSS Field: one slot,
    //    error over description, reserved when empty) --

    @Test
    fun errorOutranksDescription() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.ERROR,
            FieldCompositionPolicy.supportingSlot(
                error = "Bad address",
                description = "We check this as you type",
                descriptionIsError = false,
                reserveSupportingSlot = true,
            ),
        )
    }

    @Test
    fun errorOutranksReserve() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.ERROR,
            FieldCompositionPolicy.supportingSlot(
                error = "Bad address",
                description = null,
                descriptionIsError = false,
                reserveSupportingSlot = true,
            ),
        )
    }

    @Test
    fun descriptionWhenNoError() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.DESCRIPTION,
            FieldCompositionPolicy.supportingSlot(
                error = null,
                description = "Balance: 1.0 SOL",
                descriptionIsError = false,
                reserveSupportingSlot = true,
            ),
        )
    }

    @Test
    fun descriptionErrorStylingWhenFlagged() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.DESCRIPTION_ERROR,
            FieldCompositionPolicy.supportingSlot(
                error = null,
                description = "Could not load staking costs",
                descriptionIsError = true,
                reserveSupportingSlot = false,
            ),
        )
    }

    @Test
    fun descriptionErrorFlagWithoutDescriptionFallsThrough() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.RESERVED,
            FieldCompositionPolicy.supportingSlot(
                error = null,
                description = null,
                descriptionIsError = true,
                reserveSupportingSlot = true,
            ),
        )
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.NONE,
            FieldCompositionPolicy.supportingSlot(
                error = null,
                description = null,
                descriptionIsError = true,
                reserveSupportingSlot = false,
            ),
        )
    }

    @Test
    fun reservedWhenErrorCapableAndEmpty() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.RESERVED,
            FieldCompositionPolicy.supportingSlot(
                error = null,
                description = null,
                descriptionIsError = false,
                reserveSupportingSlot = true,
            ),
        )
    }

    @Test
    fun noneWhenNothingToSay() {
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.NONE,
            FieldCompositionPolicy.supportingSlot(
                error = null,
                description = null,
                descriptionIsError = false,
                reserveSupportingSlot = false,
            ),
        )
    }

    @Test
    fun blankErrorStillOccupiesTheErrorSlot() {
        // Non-null is the whole rule: whether a string is
        // worth showing is the caller's decision, made
        // where the error is produced — the slot does not
        // second-guess it.
        assertEquals(
            FieldCompositionPolicy.SupportingSlot.ERROR,
            FieldCompositionPolicy.supportingSlot(
                error = "",
                description = null,
                descriptionIsError = false,
                reserveSupportingSlot = false,
            ),
        )
    }

    // -- Chrome emphasis (error, then disabled, then focus) --

    @Test
    fun chromeErrorOutranksFocus() {
        assertEquals(
            FieldCompositionPolicy.ChromeState.ERROR,
            FieldCompositionPolicy.chromeState(isError = true, enabled = true, focused = true),
        )
    }

    @Test
    fun chromeErrorOutranksDisabled() {
        assertEquals(
            FieldCompositionPolicy.ChromeState.ERROR,
            FieldCompositionPolicy.chromeState(isError = true, enabled = false, focused = false),
        )
    }

    @Test
    fun chromeDisabledOutranksFocus() {
        assertEquals(
            FieldCompositionPolicy.ChromeState.DISABLED,
            FieldCompositionPolicy.chromeState(isError = false, enabled = false, focused = true),
        )
    }

    @Test
    fun chromeFocusedWhenEnabledAndFocused() {
        assertEquals(
            FieldCompositionPolicy.ChromeState.FOCUSED,
            FieldCompositionPolicy.chromeState(isError = false, enabled = true, focused = true),
        )
    }

    @Test
    fun chromeRestingOtherwise() {
        assertEquals(
            FieldCompositionPolicy.ChromeState.RESTING,
            FieldCompositionPolicy.chromeState(isError = false, enabled = true, focused = false),
        )
    }

    // -- The focus treatment (feedback tier, via Motion) --

    @Test
    fun focusDurationFollowsTheFeedbackTier() {
        assertEquals(150, FieldCompositionPolicy.focusDurationMs(1f))
        assertEquals(75, FieldCompositionPolicy.focusDurationMs(0.5f))
        assertEquals(300, FieldCompositionPolicy.focusDurationMs(2f))
        assertEquals(0, FieldCompositionPolicy.focusDurationMs(0f))
    }

    @Test
    fun fieldFocusSpecIsTheFeedbackTierOnEaseInOut() {
        val spec = Motion.fieldFocusSpec(1f)
        assertEquals(Motion.FEEDBACK_MS, spec.durationMillis)
        assertEquals(Motion.EaseInOut, spec.easing)
        assertEquals(0, Motion.fieldFocusSpec(0f).durationMillis)
    }
}
