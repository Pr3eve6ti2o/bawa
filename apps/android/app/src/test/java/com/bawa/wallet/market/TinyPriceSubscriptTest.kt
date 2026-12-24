package com.bawa.wallet.market

import com.bawa.wallet.ui.FiatCurrency
import com.bawa.wallet.ui.FiatMoney
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/**
 * Zero-count notation (Bawa, 16 Dec 2026): more than two
 * zeros after the decimal point collapse into a subscript
 * count — $0.000003476 reads $0.0₅3476 everywhere a token
 * price displays. Boundary, rounding and accessibility pins.
 */
class TinyPriceSubscriptTest {

    private fun fmt(v: String): String? =
        TinyPricePolicy.format(BigDecimal(v), "$", BigDecimal.ONE)

    @Test
    fun twoZerosStayPlain() {
        assertEquals("$0.002458", fmt("0.002458"))
        assertEquals("$0.001405", fmt("0.001405"))
        assertEquals("$0.009999", fmt("0.009999"))
    }

    @Test
    fun threeOrMoreZerosCollapse() {
        assertEquals("$0.0₃123", fmt("0.000123"))
        assertEquals("$0.0₄123", fmt("0.0000123"))
        assertEquals("$0.0₅3476", fmt("0.000003476"))
        assertEquals("$0.0₆1235", fmt("0.000000123456"))
    }

    @Test
    fun tenPlusZerosTwoDigitSubscript() {
        assertEquals("$0.0₁₀1234", fmt("0.00000000001234"))
        assertEquals("$0.0₁₂9877", fmt("0.00000000000098765"))
    }

    @Test
    fun roundingCountsShownZeros() {
        // 0.0000099999 rounds (4sf) to 0.00001: shown zeros
        // are 4, so the count is ₄ — never the raw input's 5.
        assertEquals("$0.0₄1", fmt("0.0000099999"))
        // 0.0099999 rounds to the 0.01 threshold: plain.
        assertEquals("$0.01", fmt("0.0099999"))
        // Trailing zeros strip before counting significant part.
        assertEquals("$0.0₅18", fmt("0.0000018000"))
    }

    @Test
    fun spokenAndPlainKeepEveryZero() {
        assertEquals(
            "$0.000003476",
            TinyPricePolicy.spoken(BigDecimal("0.000003476"), "$", BigDecimal.ONE),
        )
        assertEquals(
            "$0.000003476",
            FiatMoney.spokenPrice(BigDecimal("0.000003476"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // CSV / machine-readable opt-out.
        assertEquals(
            "$0.000003476",
            FiatMoney.formatPrice(
                BigDecimal("0.000003476"), FiatCurrency.USD, BigDecimal.ONE,
                subscript = false,
            ),
        )
        assertEquals(
            "$0.0₅3476",
            FiatMoney.formatPrice(BigDecimal("0.000003476"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun declinesAndCurrencyConversion() {
        assertNull(fmt("0.01"))
        assertNull(fmt("0"))
        assertNull(fmt("-0.000001"))
        // Converted value decides: PEPE in INR still collapses.
        assertEquals(
            "₹0.0₃307",
            TinyPricePolicy.format(BigDecimal("0.000003489"), "₹", BigDecimal("88")),
        )
        // A price tiny in USD but >= 0.01 converted stays out.
        assertNull(
            TinyPricePolicy.format(BigDecimal("0.0002"), "₹", BigDecimal("88")),
        )
    }
}
