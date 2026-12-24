package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DS-7 (S15): the collectible detail media's zoom bounds
 * (ui/NftZoomPolicy.kt) — the scale range and the pan
 * travel. At rest scale the only legal offset is zero,
 * which is what makes returning to 1× a return to the
 * shipped framing by construction.
 */
class NftZoomPolicyTest {

    @Test
    fun scaleClampsAtRestBelowOne() {
        assertEquals(1f, NftZoomPolicy.clampScale(0.5f), 0.0f)
        assertEquals(1f, NftZoomPolicy.clampScale(1f), 0.0f)
        assertEquals(1f, NftZoomPolicy.MIN_SCALE, 0.0f)
    }

    @Test
    fun scaleClampsAtTheMaximum() {
        assertEquals(4f, NftZoomPolicy.MAX_SCALE, 0.0f)
        assertEquals(4f, NftZoomPolicy.clampScale(9f), 0.0f)
        assertEquals(4f, NftZoomPolicy.clampScale(4f), 0.0f)
    }

    @Test
    fun scaleInsideTheRangePassesThrough() {
        assertEquals(2.5f, NftZoomPolicy.clampScale(2.5f), 0.0f)
    }

    @Test
    fun noTravelAtRestScale() {
        assertEquals(0f, NftZoomPolicy.maxOffset(400f, 1f), 0.0f)
        assertEquals(0f, NftZoomPolicy.clampOffset(120f, 400f, 1f), 0.0f)
        assertEquals(0f, NftZoomPolicy.clampOffset(-120f, 400f, 1f), 0.0f)
    }

    @Test
    fun travelIsHalfTheOvershoot() {
        // A 400 px frame at 2× overshoots by 400 px — 200 to
        // each side; at 4× it overshoots by 1200 — 600 each.
        assertEquals(200f, NftZoomPolicy.maxOffset(400f, 2f), 0.0f)
        assertEquals(600f, NftZoomPolicy.maxOffset(400f, 4f), 0.0f)
    }

    @Test
    fun offsetClampsToTheTravel() {
        assertEquals(200f, NftZoomPolicy.clampOffset(250f, 400f, 2f), 0.0f)
        assertEquals(-200f, NftZoomPolicy.clampOffset(-250f, 400f, 2f), 0.0f)
        assertEquals(50f, NftZoomPolicy.clampOffset(50f, 400f, 2f), 0.0f)
    }
}
