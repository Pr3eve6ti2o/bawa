package com.bawa.wallet.market

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * QA-003: the chart-vs-price sanity band. The register's
 * wrong-scale case (a ~$1 series under a $1,462.97 header,
 * and its mirror) must discard; ordinary movement inside
 * the factor-2 band must not.
 */
class ChartSeriesSanityTest {

    private fun closes(vararg values: String): List<BigDecimal> =
        values.map { BigDecimal(it) }

    @Test
    fun stablecoinSeriesUnderAnEthHeaderIsDiscarded() {
        assertFalse(
            ChartSeriesSanity.consistentWith(
                BigDecimal("1462.97"),
                closes("0.994864", "0.9991", "1.0000"),
            ),
        )
    }

    @Test
    fun ethSeriesUnderAStablecoinHeaderIsDiscarded() {
        assertFalse(
            ChartSeriesSanity.consistentWith(
                BigDecimal("1.0001"),
                closes("1450.0", "1462.97"),
            ),
        )
    }

    @Test
    fun ordinaryMovementInsideTheBandIsKept() {
        assertTrue(
            ChartSeriesSanity.consistentWith(
                BigDecimal("1457.40"),
                closes("1390.0", "1440.5", "1457.40"),
            ),
        )
        // A hard intra-range move: last close at 60% of the
        // reference is inside the factor-2 band.
        assertTrue(
            ChartSeriesSanity.consistentWith(
                BigDecimal("100"),
                closes("95", "60"),
            ),
        )
        // The band edge itself is consistent (the
        // PairPriceSanity rule is inclusive).
        assertTrue(
            ChartSeriesSanity.consistentWith(
                BigDecimal("100"),
                closes("200"),
            ),
        )
        assertFalse(
            ChartSeriesSanity.consistentWith(
                BigDecimal("100"),
                closes("201"),
            ),
        )
    }

    @Test
    fun missingReferenceOrEmptySeriesJudgesNothing() {
        assertTrue(ChartSeriesSanity.consistentWith(null, closes("1", "2")))
        assertTrue(ChartSeriesSanity.consistentWith(BigDecimal.ZERO, closes("1")))
        assertTrue(ChartSeriesSanity.consistentWith(BigDecimal("100"), emptyList()))
    }

    // DEEP-FIX (DL-142): a non-positive LAST close judged
    // against a stated price is inconsistent — a dead price
    // is not a plottable series. (The old pin asserted the
    // zero-close case passed; that was the defect.)
    @Test
    fun nonPositiveLastCloseIsDiscarded() {
        assertFalse(
            ChartSeriesSanity.consistentWith(
                BigDecimal("100"),
                closes("95", "0"),
            ),
        )
        assertFalse(
            ChartSeriesSanity.consistentWith(
                BigDecimal("100"),
                closes("95", "-3"),
            ),
        )
        // With no stated price there is still nothing to
        // contradict: the series stands.
        assertTrue(ChartSeriesSanity.consistentWith(null, closes("0")))
    }
}
