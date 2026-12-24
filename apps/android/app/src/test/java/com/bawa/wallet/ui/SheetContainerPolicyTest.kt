package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-2 (X5): the sheet & dialog container's decisions —
 * which sheets may rest partially expanded, which lift
 * for the keyboard, where the scroll-edge fades exist,
 * and how the dialog entrance maps progress to alpha and
 * scale. The container (ui/SheetContainer.kt) is a thin
 * shell over these: every adopted sheet states its kind
 * once at its call site, and these functions are the whole
 * of what the kind decides.
 */
class SheetContainerPolicyTest {

    // -- Detents (MAPPING X5: pickers may rest partial;
    //    review and gate sheets always open full) --

    @Test
    fun pickerMayRestPartiallyExpanded() {
        assertEquals(
            SheetContainerPolicy.Detents.PARTIAL_ALLOWED,
            SheetContainerPolicy.detents(SheetContainerPolicy.SheetKind.PICKER),
        )
        assertFalse(SheetContainerPolicy.skipPartiallyExpanded(SheetContainerPolicy.SheetKind.PICKER))
    }

    @Test
    fun formSheetAlwaysOpensFull() {
        assertEquals(
            SheetContainerPolicy.Detents.FULL_ONLY,
            SheetContainerPolicy.detents(SheetContainerPolicy.SheetKind.FORM),
        )
        assertTrue(SheetContainerPolicy.skipPartiallyExpanded(SheetContainerPolicy.SheetKind.FORM))
    }

    @Test
    fun fullSheetAlwaysOpensFull() {
        assertEquals(
            SheetContainerPolicy.Detents.FULL_ONLY,
            SheetContainerPolicy.detents(SheetContainerPolicy.SheetKind.FULL),
        )
        assertTrue(SheetContainerPolicy.skipPartiallyExpanded(SheetContainerPolicy.SheetKind.FULL))
    }

    // -- Keyboard lift (COSS Drawer: the drawer lifts with
    //    the software keyboard; a sheet with nothing to
    //    type into never moves for it) --

    @Test
    fun pickerLiftsForItsSearchField() {
        assertTrue(SheetContainerPolicy.keyboardLift(SheetContainerPolicy.SheetKind.PICKER))
    }

    @Test
    fun formSheetLiftsForItsField() {
        assertTrue(SheetContainerPolicy.keyboardLift(SheetContainerPolicy.SheetKind.FORM))
    }

    @Test
    fun fullSheetDoesNotLift() {
        assertFalse(SheetContainerPolicy.keyboardLift(SheetContainerPolicy.SheetKind.FULL))
    }

    // -- Scroll-edge fades: an edge fades only where
    //    content actually scrolls away under it --

    @Test
    fun topFadeExistsOnlyWhenScrolledDown() {
        assertEquals(1f, SheetEdgeFadePolicy.topAlpha(canScrollBackward = true), 0f)
        assertEquals(0f, SheetEdgeFadePolicy.topAlpha(canScrollBackward = false), 0f)
    }

    @Test
    fun bottomFadeExistsOnlyWhileMoreWaitsBelow() {
        assertEquals(1f, SheetEdgeFadePolicy.bottomAlpha(canScrollForward = true), 0f)
        assertEquals(0f, SheetEdgeFadePolicy.bottomAlpha(canScrollForward = false), 0f)
    }

    @Test
    fun fadeHeightIsTheRecordedRun() {
        assertEquals(24, SheetEdgeFadePolicy.FADE_HEIGHT_DP)
    }

    // -- Dialog entrance: overlay tier on the entrance
    //    curve, scale from the recorded start to rest,
    //    and the reduced-motion snap --

    @Test
    fun dialogEntranceRunsAtTheOverlayTier() {
        assertEquals(Motion.OVERLAY_MS, DialogEntrancePolicy.enterMs(1f))
        assertEquals(300, DialogEntrancePolicy.enterMs(1f))
        assertEquals(150, DialogEntrancePolicy.enterMs(0.5f))
        assertEquals(600, DialogEntrancePolicy.enterMs(2f))
        assertEquals(0, DialogEntrancePolicy.enterMs(0f))
    }

    @Test
    fun dialogEntranceSpecMatchesThePolicyDuration() {
        assertEquals(300, Motion.dialogEnterSpec(1f).durationMillis)
        assertEquals(0, Motion.dialogEnterSpec(0f).durationMillis)
        assertEquals(Motion.EnterEasing, Motion.dialogEnterSpec(1f).easing)
    }

    @Test
    fun dialogScaleTravelsFromItsStartToRest() {
        assertEquals(DialogEntrancePolicy.FROM_SCALE, DialogEntrancePolicy.scale(0f), 0f)
        assertEquals(0.96f, DialogEntrancePolicy.scale(0f), 0f)
        assertEquals(0.98f, DialogEntrancePolicy.scale(0.5f), 0.0001f)
        assertEquals(1f, DialogEntrancePolicy.scale(1f), 0f)
        // Out-of-range progress clamps to the endpoints —
        // the panel never shrinks past its start or grows
        // past rest.
        assertEquals(0.96f, DialogEntrancePolicy.scale(-1f), 0f)
        assertEquals(1f, DialogEntrancePolicy.scale(2f), 0f)
    }

    @Test
    fun dialogAlphaIsTheClampedProgress() {
        assertEquals(0f, DialogEntrancePolicy.alpha(0f), 0f)
        assertEquals(0.5f, DialogEntrancePolicy.alpha(0.5f), 0f)
        assertEquals(1f, DialogEntrancePolicy.alpha(1f), 0f)
        assertEquals(0f, DialogEntrancePolicy.alpha(-0.25f), 0f)
        assertEquals(1f, DialogEntrancePolicy.alpha(1.25f), 0f)
    }

    @Test
    fun dialogEntranceSnapsUnderReducedMotion() {
        assertFalse(DialogEntrancePolicy.shouldAnimate(0f))
        assertTrue(DialogEntrancePolicy.shouldAnimate(1f))
        assertTrue(DialogEntrancePolicy.shouldAnimate(0.5f))
    }
}
