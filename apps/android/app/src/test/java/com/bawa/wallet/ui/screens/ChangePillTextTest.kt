package com.bawa.wallet.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

/**
 * S8: the one change-pill formatting path shared by the token
 * page and the portfolio rows — arrow by sign, signed percent
 * at 2dp (the pre-existing formatChange rounding).
 */
class ChangePillTextTest {
    @Test
    fun positiveChangeGetsUpArrowAndPlus() {
        assertEquals("▲ +2.34%", changePillText(BigDecimal("2.34")))
        assertEquals("▲ +2.84%", changePillText(BigDecimal("2.835")))
    }

    @Test
    fun negativeChangeGetsDownArrowAndMinus() {
        assertEquals("▼ -0.45%", changePillText(BigDecimal("-0.45")))
        assertEquals("▼ -1.84%", changePillText(BigDecimal("-1.842")))
    }

    @Test
    fun zeroIsNeutral() {
        // Round 3 (pin moved deliberately): zero is not a
        // gain — no arrow, no plus, neutral tone. A tiny
        // change rounding to 0.00% is neutral too.
        assertEquals("0.00%", changePillText(BigDecimal.ZERO))
        assertEquals("0.00%", changePillText(BigDecimal("0.004")))
        assertEquals("0.00%", changePillText(BigDecimal("-0.004")))
    }
}
