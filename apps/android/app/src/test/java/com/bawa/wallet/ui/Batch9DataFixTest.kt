package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.math.BigDecimal

/**
 * BATCH9-DATA (DR-13c remainder, measured 17 Dec 2026):
 * negative fiat figures put the sign before the symbol in
 * every plain formatter, matching absurdText (F-05) and
 * formatCompact (DL-237). Before: formatPrice(-0.0012) read
 * "$-0.0012", formatAmount(-1.23) read "$-1.23", and a
 * negative price at/above $0.01 took the 4dp branch.
 */
class Batch9DataFixTest {

    @Test
    fun negativeSignBeforeSymbolEveryPlainFormatter() {
        assertEquals(
            "-$0.0012",
            FiatMoney.formatPrice(BigDecimal("-0.0012"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "-$1.23",
            FiatMoney.formatPrice(BigDecimal("-1.234"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "-$1.23",
            FiatMoney.formatAmount(BigDecimal("-1.234"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "-$1,234.56",
            FiatMoney.formatGrouped(BigDecimal("-1234.56"), FiatCurrency.USD, BigDecimal.ONE),
        )
        for (out in listOf(
            FiatMoney.formatPrice(BigDecimal("-0.0012"), FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatAmount(BigDecimal("-1.23"), FiatCurrency.USD, BigDecimal.ONE),
            FiatMoney.formatGrouped(BigDecimal("-1.23"), FiatCurrency.USD, BigDecimal.ONE),
        )) {
            assertFalse(out, out.contains("$-"))
        }
    }

    @Test
    fun positiveShapesUnchanged() {
        assertEquals(
            "$0.0012",
            FiatMoney.formatPrice(BigDecimal("0.0012"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$1.23",
            FiatMoney.formatAmount(BigDecimal("1.234"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.00",
            FiatMoney.formatAmount(BigDecimal.ZERO, FiatCurrency.USD, BigDecimal.ONE),
        )
    }
}
