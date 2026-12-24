package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * VU3: the allocation math — priced-only slices, the unpriced
 * exclusion counted (never silently renormalised), the Other
 * grouping (count cap + sub-1% shares), deterministic order,
 * and the honest percent text.
 */
class AllocationPolicyTest {

    private fun holding(id: String, label: String, value: String?) =
        AllocationPolicy.Holding(id, label, value?.let { BigDecimal(it) })

    @Test
    fun sharesAreFractionsOfThePricedTotal() {
        val result = AllocationPolicy.compute(
            listOf(
                holding("a", "Ethereum", "300"),
                holding("b", "USD Coin", "100"),
            ),
        )
        assertEquals(0, BigDecimal("400").compareTo(result.pricedTotalUsd))
        assertEquals(2, result.slices.size)
        // Sorted by value descending: Ethereum first.
        assertEquals("Ethereum", result.slices[0].label)
        assertEquals(0, BigDecimal("0.75").compareTo(result.slices[0].share))
        assertEquals(0, BigDecimal("0.25").compareTo(result.slices[1].share))
        assertEquals(0, result.unpricedCount)
    }

    @Test
    fun unpricedHoldingsAreExcludedAndCounted() {
        val result = AllocationPolicy.compute(
            listOf(
                holding("a", "Ethereum", "100"),
                holding("b", "Mystery Token", null),
                holding("c", "Other Unknown", null),
            ),
        )
        // The donut renormalises over priced holdings ONLY, and
        // says so via the count — Ethereum is 100% of the priced
        // total, not 100% of the portfolio.
        assertEquals(1, result.slices.size)
        assertEquals(0, BigDecimal.ONE.compareTo(result.slices[0].share))
        assertEquals(2, result.unpricedCount)
    }

    @Test
    fun zeroValuePricedHoldingsAreNotUnpriced() {
        val result = AllocationPolicy.compute(
            listOf(
                holding("a", "Ethereum", "100"),
                holding("b", "Dust", "0"),
            ),
        )
        assertEquals(1, result.slices.size)
        assertEquals(0, result.unpricedCount)
    }

    @Test
    fun nothingPricedMeansNoSlices() {
        val result = AllocationPolicy.compute(
            listOf(holding("a", "Unknown", null)),
        )
        assertTrue(result.slices.isEmpty())
        assertEquals(0, BigDecimal.ZERO.compareTo(result.pricedTotalUsd))
        assertEquals(1, result.unpricedCount)
    }

    @Test
    fun slicesCapAtSevenAndTheTailGroupsIntoOther() {
        // 10 equal holdings: 7 keep slices, 3 group into Other.
        val holdings = (1..10).map { holding("h$it", "Token $it", "100") }
        val result = AllocationPolicy.compute(holdings)
        assertEquals(8, result.slices.size)
        val other = result.slices.last()
        assertTrue(other.isOther)
        assertEquals(3, other.memberCount)
        assertEquals(-1, other.colorIndex)
        assertEquals(0, BigDecimal("0.3").compareTo(other.share))
        // Real slices carry their rank as the palette slot.
        result.slices.dropLast(1).forEachIndexed { index, slice ->
            assertEquals(index, slice.colorIndex)
            assertFalse(slice.isOther)
        }
    }

    @Test
    fun subOnePercentSharesGroupIntoOther() {
        // A 0.5% holding groups even though slice slots remain.
        val result = AllocationPolicy.compute(
            listOf(
                holding("a", "Ethereum", "995"),
                holding("b", "Dust Token", "5"),
            ),
        )
        assertEquals(2, result.slices.size)
        assertTrue(result.slices[1].isOther)
        assertEquals(1, result.slices[1].memberCount)
    }

    @Test
    fun largestHoldingAlwaysKeepsItsSlice() {
        // 200 equal dust holdings: every share is 0.5%, under
        // MIN_SHARE — the largest still keeps a slice, the rest
        // are Other (an all-Other donut would say nothing).
        val holdings = (1..200).map { holding("h$it", "Token $it", "1") }
        val result = AllocationPolicy.compute(holdings)
        assertEquals(2, result.slices.size)
        assertFalse(result.slices[0].isOther)
        assertTrue(result.slices[1].isOther)
        assertEquals(199, result.slices[1].memberCount)
    }

    @Test
    fun tiesBreakByLabelForDeterminism() {
        val result = AllocationPolicy.compute(
            listOf(
                holding("z", "Zebra", "100"),
                holding("a", "Apple", "100"),
            ),
        )
        assertEquals("Apple", result.slices[0].label)
        assertEquals("Zebra", result.slices[1].label)
    }

    @Test
    fun sharePercentTextIsHonestAtTheEdges() {
        assertEquals("42.4%", AllocationPolicy.sharePercentText(BigDecimal("0.424")))
        assertEquals("100.0%", AllocationPolicy.sharePercentText(BigDecimal.ONE))
        // A real share that rounds to 0.0 never claims zero.
        assertEquals("<0.1%", AllocationPolicy.sharePercentText(BigDecimal("0.0004")))
        assertEquals("0.0%", AllocationPolicy.sharePercentText(BigDecimal.ZERO))
    }
}
