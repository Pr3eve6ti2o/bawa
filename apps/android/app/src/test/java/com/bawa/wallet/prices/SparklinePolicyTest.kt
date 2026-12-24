package com.bawa.wallet.prices

import com.bawa.wallet.prices.SparklinePolicy.Window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * VU2: the sparkline policy — relative checkpoints from sourced
 * window changes, the minimum-evidence rule, downsampling that
 * never smooths a spike away, and direction.
 */
class SparklinePolicyTest {

    private fun bd(s: String) = BigDecimal(s)

    @Test
    fun relativePriceInvertsTheChange() {
        // +25% over the window: the price then was 1 / 1.25 = 0.8 of now.
        assertEquals(0, bd("0.8").compareTo(SparklinePolicy.relativePrice(bd("25"))))
        // −20%: the price then was 1 / 0.8 = 1.25 of now.
        assertEquals(0, bd("1.25").compareTo(SparklinePolicy.relativePrice(bd("-20"))))
        // No change: the checkpoint is now itself.
        assertEquals(0, bd("1").compareTo(SparklinePolicy.relativePrice(bd("0"))))
    }

    @Test
    fun relativePriceRefusesACollapsedPrice() {
        // −100% (or worse) means the price then was not positive:
        // no honest checkpoint exists.
        assertNull(SparklinePolicy.relativePrice(bd("-100")))
        assertNull(SparklinePolicy.relativePrice(bd("-150")))
    }

    @Test
    fun seriesOrdersOldestToNewestAndEndsAtNow() {
        val series = SparklinePolicy.series(
            mapOf(
                Window.M5 to bd("0"),
                Window.H24 to bd("25"),
                Window.H1 to bd("0"),
                Window.H6 to bd("0"),
            ),
        )!!
        // h24 checkpoint first (0.8), then h6/h1 (1.0), m5 (1.0), now (1).
        assertEquals(5, series.size)
        assertEquals(0, bd("0.8").compareTo(series.first()))
        assertEquals(0, bd("1").compareTo(series.last()))
    }

    @Test
    fun seriesNeedsTwoUsableWindows() {
        // One window only: below the minimum evidence.
        assertNull(SparklinePolicy.series(mapOf(Window.H24 to bd("5"))))
        // Two windows, one unusable (−100): still below.
        assertNull(
            SparklinePolicy.series(
                mapOf(Window.H24 to bd("-100"), Window.H6 to bd("5")),
            ),
        )
        // Exactly two usable windows: a series exists (2 + now).
        val series = SparklinePolicy.series(
            mapOf(Window.H24 to bd("5"), Window.H6 to bd("2")),
        )!!
        assertEquals(3, series.size)
    }

    @Test
    fun downsamplePassesShortSeriesThrough() {
        val points = listOf(bd("1"), bd("2"), bd("3"))
        assertEquals(points, SparklinePolicy.downsample(points))
    }

    @Test
    fun downsamplePreservesEndsAndInteriorExtremes() {
        // 30 points: a spike to 100 at index 10 and a dip to −50
        // at index 20 must both survive a cap of 10.
        val points = (0 until 30).map { i ->
            when (i) {
                10 -> bd("100")
                20 -> bd("-50")
                else -> bd("10")
            }
        }
        val out = SparklinePolicy.downsample(points, cap = 10)
        assertTrue(out.size <= 10)
        assertEquals(points.first(), out.first())
        assertEquals(points.last(), out.last())
        assertTrue(out.contains(bd("100")))
        assertTrue(out.contains(bd("-50")))
    }

    @Test
    fun directionComparesFirstToLast() {
        assertEquals(1, SparklinePolicy.direction(listOf(bd("0.9"), bd("1"))))
        assertEquals(-1, SparklinePolicy.direction(listOf(bd("1.1"), bd("1"))))
        assertEquals(0, SparklinePolicy.direction(listOf(bd("1"), bd("1"))))
        assertEquals(0, SparklinePolicy.direction(listOf(bd("1"))))
    }

    // DEEP-FIX (DL-123): the cap contract at its boundary.
    @Test
    fun downsampleHonoursCapsBelowTwo() {
        val points = listOf("1", "5", "2", "8", "3").map { BigDecimal(it) }
        assertTrue(SparklinePolicy.downsample(points, cap = 0).isEmpty())
        assertTrue(SparklinePolicy.downsample(points, cap = -3).isEmpty())
        assertEquals(listOf(BigDecimal("1")), SparklinePolicy.downsample(points, cap = 1))
    }
}
