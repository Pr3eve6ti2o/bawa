package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DS-1 (X3): the list entrance's decisions — the stagger
 * arithmetic and the animate/at-rest rule. Magic UI's
 * Animated List cascades at 1000 ms per item; the native
 * translation caps the step at 40 ms and the total delay at
 * the tenth item, animates an item only on its first
 * composition in its list's registry, and never animates
 * under reduced motion (ui/ListEntrance.kt).
 */
class ListEntrancePolicyTest {

    @Test
    fun staggerStepIsAtTheMappingCap() {
        assertEquals(40, ListEntrancePolicy.STAGGER_STEP_MS)
        assertEquals(0, ListEntrancePolicy.delayMs(0))
        assertEquals(40, ListEntrancePolicy.delayMs(1))
        assertEquals(80, ListEntrancePolicy.delayMs(3)) // Step 4 cap: 80+200≤300
    }

    @Test
    fun staggerDelayCapsAtTheTenthItem() {
        // Item 10 and everything beyond it wait the same
        // 400 ms — a long list's tail never trails seconds
        // behind its head.
        assertEquals(80, ListEntrancePolicy.delayMs(10))
        assertEquals(80, ListEntrancePolicy.delayMs(11))
        assertEquals(80, ListEntrancePolicy.delayMs(250))
    }

    @Test
    fun staggerDelayClampsNegativeIndices() {
        assertEquals(0, ListEntrancePolicy.delayMs(-1))
        assertEquals(0, ListEntrancePolicy.delayMs(-100))
    }

    @Test
    fun fadeTierIsTheContentTier() {
        assertEquals(Motion.CONTENT_MS, ListEntrancePolicy.FADE_MS)
        assertEquals(200, ListEntrancePolicy.FADE_MS)
    }

    @Test
    fun firstCompositionAnimates() {
        assertTrue(ListEntrancePolicy.shouldAnimate(alreadySeen = false, animatorScale = 1f))
        assertTrue(ListEntrancePolicy.shouldAnimate(alreadySeen = false, animatorScale = 0.5f))
    }

    @Test
    fun anAlreadySeenItemNeverReanimates() {
        // The refresh rule: re-ordered or re-published items
        // render at rest — entrances never replay on updates.
        assertFalse(ListEntrancePolicy.shouldAnimate(alreadySeen = true, animatorScale = 1f))
        assertFalse(ListEntrancePolicy.shouldAnimate(alreadySeen = true, animatorScale = 0.5f))
    }

    @Test
    fun reducedMotionNeverAnimates() {
        assertFalse(ListEntrancePolicy.shouldAnimate(alreadySeen = false, animatorScale = 0f))
        assertFalse(ListEntrancePolicy.shouldAnimate(alreadySeen = true, animatorScale = 0f))
    }
}
