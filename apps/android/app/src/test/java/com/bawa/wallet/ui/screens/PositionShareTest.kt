package com.bawa.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * U12: the position card's share-of-portfolio math — the honest
 * cases (a share of the very total the hero displays) and the
 * omissions (anything that would divide by a partial or absent
 * total is no share at all).
 */
class PositionShareTest {

    @Test
    fun shareIsValueOverDisplayedTotal() {
        // The U12 fixture pair: $2,130.49 of a $5,850.00 portfolio.
        val share = positionSharePercent(BigDecimal("2130.49"), BigDecimal("5850"))!!
        assertTrue(share.compareTo(BigDecimal("36.4186")) > 0)
        assertTrue(share.compareTo(BigDecimal("36.4187")) < 0)
        assertEquals("36.42%", formatSharePercent(share))
    }

    @Test
    fun wholePortfolioIsAHundredPercent() {
        val share = positionSharePercent(BigDecimal("500"), BigDecimal("500"))!!
        assertEquals("100.00%", formatSharePercent(share))
    }

    @Test
    fun zeroValueIsARealZeroShare() {
        // A priced asset worth nothing in a non-empty portfolio:
        // 0.00% is the truth, and it is shown.
        val share = positionSharePercent(BigDecimal.ZERO, BigDecimal("500"))!!
        assertEquals("0.00%", formatSharePercent(share))
    }

    @Test
    fun unavailableInputsOmitTheShare() {
        assertNull("unpriced asset", positionSharePercent(null, BigDecimal("500")))
        assertNull("total not loaded", positionSharePercent(BigDecimal("5"), null))
        assertNull("both missing", positionSharePercent(null, null))
        assertNull("empty portfolio", positionSharePercent(BigDecimal.ZERO, BigDecimal.ZERO))
        assertNull("zero total, real value", positionSharePercent(BigDecimal("5"), BigDecimal.ZERO))
    }

    @Test
    fun tinyShareNeverRoundsToZero() {
        // $1 of $100,000,000 is a real holding; "0.00%" would deny it.
        val share = positionSharePercent(BigDecimal("1"), BigDecimal("100000000"))!!
        assertEquals("<0.01%", formatSharePercent(share))
        // …while a share that genuinely rounds to a visible figure
        // keeps the plain form.
        assertEquals("0.01%", formatSharePercent(BigDecimal("0.014")))
        assertEquals("12.30%", formatSharePercent(BigDecimal("12.3")))
    }
}
