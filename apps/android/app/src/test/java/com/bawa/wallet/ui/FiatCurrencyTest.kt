package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * S2: the conversion/formatting rule itself — every screen must
 * apply the same one. The USD cases pin byte-identity with the
 * pre-S2 output: selecting USD must be a perfect no-op.
 */
class FiatCurrencyTest {

    @Test
    fun prefsKeysAreStable() {
        // The ViewModel, the service cache and the UI agree on
        // these keys; renaming one would silently drop every
        // user's saved choice and cached rates.
        assertEquals("fiat_currency", FiatMoney.PREF_KEY)
        assertEquals("fx_rates_fetched_at", FiatMoney.RATES_AT_KEY)
        assertEquals("fx_rate_eur", FiatMoney.rateKey(FiatCurrency.EUR))
        assertEquals("fx_rate_inr", FiatMoney.rateKey(FiatCurrency.INR))
    }

    @Test
    fun codesAndSymbols() {
        assertEquals("$", FiatCurrency.USD.symbol)
        assertEquals("€", FiatCurrency.EUR.symbol)
        assertEquals("£", FiatCurrency.GBP.symbol)
        assertEquals("₹", FiatCurrency.INR.symbol)
        assertEquals(FiatCurrency.INR, FiatCurrency.fromCode("INR"))
        assertEquals(FiatCurrency.USD, FiatCurrency.fromCode("XXX"))
        assertEquals(FiatCurrency.USD, FiatCurrency.fromCode(null))
        assertEquals(FiatCurrency.USD, FiatCurrency.fromCode(""))
    }

    @Test
    fun usdAmountFormatIsGrouped() {
        // Step 4 round 2: grouped, one figure language
        // (was the S2 byte-identical "$1234.56" pin).
        assertEquals(
            "$1,234.56",
            FiatMoney.formatAmount(BigDecimal("1234.56"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.08",
            FiatMoney.formatAmount(BigDecimal("0.08"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.00",
            FiatMoney.formatAmount(BigDecimal.ZERO, FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun subCentRuleRendersLessThanOneCentNeverZero() {
        // G6 (GPT-06 §2): a non-zero value that rounds to zero
        // is "<$0.01" — "$0.00" would claim it is worth nothing.
        assertEquals(
            "<$0.01",
            FiatMoney.formatAmount(BigDecimal("0.001"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "<$0.01",
            FiatMoney.formatAmount(BigDecimal("0.0049"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // The rule applies to the converted value: 0.001 USD at
        // a 0.79 rate is still sub-cent in GBP.
        assertEquals(
            "<£0.01",
            FiatMoney.formatAmount(BigDecimal("0.001"), FiatCurrency.GBP, BigDecimal("0.79")),
        )
        // A value that rounds to a real cent is untouched.
        assertEquals(
            "$0.01",
            FiatMoney.formatAmount(BigDecimal("0.005"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // And an actual zero stays zero.
        assertEquals(
            "$0.00",
            FiatMoney.formatAmount(BigDecimal.ZERO, FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun usdPriceFormatIsByteIdenticalToBefore() {
        // Pre-S2 shape: NumberFormat US, grouped, 2dp (6dp cap
        // for sub-unit prices). "$1,711.24" is the exact string
        // the B20 token-page capture shows.
        assertEquals(
            "$1,711.24",
            FiatMoney.formatPrice(BigDecimal("1711.24"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // QA-021 supersedes the sub-$0.01 leg of this pin: the
        // register's one precision policy caps dust at 4dp, so
        // 0.000123: 3 leading zeros collapse to subscript count.
        assertEquals(
            "$0.0₃123",
            FiatMoney.formatPrice(BigDecimal("0.000123"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.50",
            FiatMoney.formatPrice(BigDecimal("0.5"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun qa021PrecisionPolicy() {
        // The register's own examples: 6dp dust beside 2dp
        // figures. At $0.01 and above everything is 2dp…
        assertEquals(
            "$0.68",
            FiatMoney.formatPrice(BigDecimal("0.681739"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.06",
            FiatMoney.formatPrice(BigDecimal("0.063631"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.01",
            FiatMoney.formatPrice(BigDecimal("0.013635"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // …below $0.01 up to 4dp…
        assertEquals(
            "$0.001405",
            FiatMoney.formatPrice(BigDecimal("0.001405"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // …and a value that would round to zero at 4dp keeps
        // the extra places rather than printing a false $0.00.
        assertEquals(
            "$0.0₄123",
            FiatMoney.formatPrice(BigDecimal("0.0000123"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun qa013GroupedHeroShape() {
        // The watch-home figure the register cites, grouped.
        assertEquals(
            "$19,044.07",
            FiatMoney.formatGrouped(BigDecimal("19044.07"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$0.00",
            FiatMoney.formatGrouped(BigDecimal.ZERO, FiatCurrency.USD, BigDecimal.ONE),
        )
        // formatAmount's sub-cent honesty carries over.
        assertEquals(
            "<$0.01",
            FiatMoney.formatGrouped(BigDecimal("0.004"), FiatCurrency.USD, BigDecimal.ONE),
        )
        // Conversion still applies before grouping.
        assertEquals(
            "₹83,250.00",
            FiatMoney.formatGrouped(BigDecimal("1000"), FiatCurrency.INR, BigDecimal("83.25")),
        )
    }

    @Test
    fun usdCompactFormatIsByteIdenticalToBefore() {
        assertEquals(
            "$1.23B",
            FiatMoney.formatCompact(BigDecimal("1230000000"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$45.60M",
            FiatMoney.formatCompact(BigDecimal("45600000"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$789.00K",
            FiatMoney.formatCompact(BigDecimal("789000"), FiatCurrency.USD, BigDecimal.ONE),
        )
        assertEquals(
            "$12.34",
            FiatMoney.formatCompact(BigDecimal("12.34"), FiatCurrency.USD, BigDecimal.ONE),
        )
    }

    @Test
    fun conversionMultipliesByTheRate() {
        assertEquals(0, BigDecimal("79.00").compareTo(FiatMoney.convert(BigDecimal("100"), BigDecimal("0.79"))))
        assertEquals(
            "₹832.50",
            FiatMoney.formatAmount(BigDecimal("10"), FiatCurrency.INR, BigDecimal("83.25")),
        )
        assertEquals(
            "€1.84",
            FiatMoney.formatPrice(BigDecimal("2"), FiatCurrency.EUR, BigDecimal("0.92")),
        )
        assertEquals(
            "£79.00",
            FiatMoney.formatAmount(BigDecimal("100"), FiatCurrency.GBP, BigDecimal("0.79")),
        )
    }

    @Test
    fun compactThresholdsApplyToTheConvertedValue() {
        // 1,000,000 USD at 83.25 is ₹83.25M — an M figure, not K.
        assertEquals(
            "₹83.25M",
            FiatMoney.formatCompact(BigDecimal("1000000"), FiatCurrency.INR, BigDecimal("83.25")),
        )
    }

    @Test
    fun displayForFallbackMatrix() {
        // USD selected: always USD x 1, whatever rates exist.
        assertEquals(
            FiatDisplay.USD_ONLY,
            FiatMoney.displayFor(FiatCurrency.USD, BigDecimal("0.92")),
        )
        assertEquals(
            FiatDisplay.USD_ONLY,
            FiatMoney.displayFor(FiatCurrency.USD, null),
        )
        // Non-USD with a known positive rate: that currency.
        assertEquals(
            FiatDisplay(FiatCurrency.INR, BigDecimal("83.25")),
            FiatMoney.displayFor(FiatCurrency.INR, BigDecimal("83.25")),
        )
        // Non-USD with no rate, or a broken one: show USD — never
        // an unconverted amount under a foreign symbol.
        assertEquals(
            FiatDisplay.USD_ONLY,
            FiatMoney.displayFor(FiatCurrency.INR, null),
        )
        assertEquals(
            FiatDisplay.USD_ONLY,
            FiatMoney.displayFor(FiatCurrency.EUR, BigDecimal.ZERO),
        )
        assertEquals(
            FiatDisplay.USD_ONLY,
            FiatMoney.displayFor(FiatCurrency.GBP, BigDecimal("-1")),
        )
    }

    @Test
    fun stalenessBoundary() {
        val now = 1_800_000_000_000L
        assertTrue(FiatMoney.isStale(0L, now))
        assertTrue(FiatMoney.isStale(-5L, now))
        assertFalse(FiatMoney.isStale(now - 1_000L, now))
        assertFalse(FiatMoney.isStale(now - FiatMoney.STALE_MS, now))
        assertTrue(FiatMoney.isStale(now - FiatMoney.STALE_MS - 1L, now))
    }
}
