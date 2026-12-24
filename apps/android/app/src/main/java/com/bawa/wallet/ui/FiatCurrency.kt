package com.bawa.wallet.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/**
 * S2: display fiat currency.
 *
 * The app values everything in USD. This file is the one place
 * that turns a USD amount into a display string in the user's
 * chosen currency: the enum, the prefs keys, and pure
 * convert/format functions — so the conversion rule itself is
 * unit-testable and every screen applies the same one (the S1
 * BalancePrivacy shape).
 *
 * The honesty rules live here too: a non-USD currency is only
 * ever rendered with a rate that was actually fetched (fresh or
 * cached). With no known rate the display falls back to USD —
 * a converted-looking number is never guessed.
 */
enum class FiatCurrency(
    val code: String,
    val symbol: String,
    // BH-712: fraction digits + grouping locale are part
    // of the currency, not a US default (JPY has no minor
    // unit in display; INR groups Indian-style 2,37,391).
    val fractionDigits: Int = 2,
    val groupingLocale: Locale = Locale.US,
) {
    USD("USD", "$"),
    EUR("EUR", "€"),
    GBP("GBP", "£"),
    INR("INR", "₹", groupingLocale = Locale.forLanguageTag("en-IN")),
    JPY("JPY", "¥", fractionDigits = 0),
    AUD("AUD", "A$"),
    CAD("CAD", "C$"),
    CHF("CHF", "CHF "),
    CNY("CNY", "¥"),
    SGD("SGD", "S$"),
    AED("AED", "AED ");

    companion object {
        /** Unknown or missing codes mean the default: USD. */
        fun fromCode(code: String?): FiatCurrency =
            entries.firstOrNull { it.code == code } ?: USD
    }
}

/**
 * What a screen should render with: a currency and the rate from
 * USD into it. Already fallback-resolved by
 * [FiatMoney.displayFor] — when this says USD × 1, the screen
 * shows plain USD even if the user picked another currency whose
 * rate is not known yet.
 */
data class FiatDisplay(val currency: FiatCurrency, val rate: BigDecimal) {
    companion object {
        val USD_ONLY = FiatDisplay(FiatCurrency.USD, BigDecimal.ONE)
    }
}

object FiatMoney {
    /** The user's selected currency code, in "wallet-settings". */
    const val PREF_KEY = "fiat_currency"

    /** Cached rate per currency: "fx_rate_eur" etc., decimal string. */
    const val RATE_KEY_PREFIX = "fx_rate_"

    /** Epoch millis of the last successful rate fetch. */
    const val RATES_AT_KEY = "fx_rates_fetched_at"

    /** Rates refresh in the background past this age (the source
     *  itself only updates daily). */
    const val STALE_MS = 12L * 60 * 60 * 1000

    fun rateKey(currency: FiatCurrency): String =
        RATE_KEY_PREFIX + currency.code.lowercase()

    fun convert(usdValue: BigDecimal, rate: BigDecimal): BigDecimal =
        usdValue.multiply(rate)

    /**
     * RETEST10H: a feed value with an absurd exponent
     * (1e100000) must never reach setScale/NumberFormat —
     * both expand it into a hundred-thousand-digit string
     * on a render path. Past 1e18 (no unit price or balance
     * is near it) the figure renders in short scientific
     * form, exact to 6 significant figures.
     */
    private val ABSURD: BigDecimal = BigDecimal("1E+18")

    private fun absurdText(converted: BigDecimal, symbol: String): String? =
        // BH-107: a user-entered amount's fiat twin must never
        // render scientific ("$2.67733E+26"). Magnitudes with a
        // bounded digit count (<= 30 integer digits — every
        // figure the amount cap can produce) fall through to
        // the grouped plain formatters; only truly absurd
        // feed exponents keep the short scientific form.
        if (converted.abs() >= ABSURD &&
            converted.abs() >= BigDecimal("1E+30")
        ) {
            // F-05: sign before the symbol ("-$1.23E+…"),
            // matching formatCompact/formatCompactSpec and
            // the sub-cent line — never "$-1.23E+…".
            (if (converted.signum() < 0) "-" else "") + symbol +
                converted.abs()
                    .round(java.math.MathContext(6, RoundingMode.HALF_UP))
                    .stripTrailingZeros().toString()
        } else {
            null
        }


    /**
     * The fallback rule, pure: USD is always USD × 1; a non-USD
     * currency renders only with a known positive rate; anything
     * else falls back to showing USD rather than a wrong number
     * under a foreign symbol.
     */
    fun displayFor(selected: FiatCurrency, knownRate: BigDecimal?): FiatDisplay =
        when {
            selected == FiatCurrency.USD -> FiatDisplay.USD_ONLY
            knownRate != null && knownRate.signum() > 0 ->
                FiatDisplay(selected, knownRate)
            else -> FiatDisplay.USD_ONLY
        }

    // B7-04: a future fetch stamp is stale, not fresh-forever.
    fun isStale(fetchedAtMillis: Long, nowMillis: Long): Boolean =
        fetchedAtMillis <= 0L || nowMillis < fetchedAtMillis ||
            nowMillis - fetchedAtMillis > STALE_MS

/**
     * BH-712: Indian digit grouping (2,37,391.68) done
     * explicitly — NumberFormat en-IN data differs between
     * JVM and Android ICU, so the locale alone cannot be
     * trusted to produce it. Other currencies keep their
     * grouping locale.
     */
    private fun groupedText(
        roundedAbs: BigDecimal,
        currency: FiatCurrency,
        fractionDigits: Int = currency.fractionDigits,
    ): String {
        if (currency != FiatCurrency.INR) {
            val formatter =
                NumberFormat.getNumberInstance(currency.groupingLocale)
            formatter.minimumFractionDigits = currency.fractionDigits
            formatter.maximumFractionDigits = fractionDigits
            return formatter.format(roundedAbs)
        }
        val plain = roundedAbs.setScale(
            fractionDigits, RoundingMode.HALF_UP,
        ).toPlainString()
        val dot = plain.indexOf('.')
        val intPart = if (dot < 0) plain else plain.substring(0, dot)
        var fracDigits = if (dot < 0) "" else plain.substring(dot + 1)
        while (fracDigits.length > currency.fractionDigits &&
            fracDigits.endsWith("0")
        ) {
            fracDigits = fracDigits.dropLast(1)
        }
        val fracPart = if (fracDigits.isEmpty()) "" else ".$fracDigits"
        if (intPart.length <= 3) return intPart + fracPart
        val last3 = intPart.takeLast(3)
        var rest = intPart.dropLast(3)
        val groups = mutableListOf<String>()
        while (rest.length > 2) {
            groups.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) groups.add(0, rest)
        return groups.joinToString(",") + "," + last3 + fracPart
    }

    /**
     * Amount shape — symbol + 2dp, thousands-grouped.
     * MAKEOVER IV step 4 round 2: populated-state proof showed
     * asset rows at $8360.75 beside grouped prices ($3,412.55)
     * and grouped activity fiat — one figure language wins.
     * The S2 byte-identical pin moved deliberately with it.
     */
    fun formatAmount(usdValue: BigDecimal, currency: FiatCurrency, rate: BigDecimal): String {
        val converted = convert(usdValue, rate)
        absurdText(converted, currency.symbol)?.let { return it }
        val rounded = converted.setScale(currency.fractionDigits, RoundingMode.HALF_UP)
        // G6 (GPT-06 §2, GPT-01 §2.2): a non-zero value that
        // rounds to zero renders "<$0.01", never "$0.00" — the
        // zero string claims the holding is worth nothing, which
        // the app does not know. An actual zero stays "$0.00".
        if (converted.signum() != 0 && rounded.signum() == 0) {
            return (if (converted.signum() < 0) "-" else "") +
                "<" + currency.symbol +
                if (currency.fractionDigits == 0) "1" else "0.01"
        }
        // BATCH9-DATA (DR-13c remainder): sign before the
        // symbol, as absurdText/formatCompact already do —
        // never "$-1.23".
        return (if (rounded.signum() < 0) "-" else "") +
            currency.symbol + groupedText(rounded.abs(), currency)
    }

    /**
     * QA-013: the hero total's shape — [formatAmount]'s rules
     * (2dp, the "<$0.01" honesty for a nonzero sub-cent value)
     * WITH thousands grouping. The hero is the one figure the
     * register found ungrouped ($19044.07) next to grouped
     * prices everywhere else; formatAmount's plain shape stays
     * byte-identical for its other callers (rows, send/swap
     * lines — the S2 pin), and the hero — own and watch, one
     * PortfolioScreen — takes this grouped form.
     */
    fun formatGrouped(usdValue: BigDecimal, currency: FiatCurrency, rate: BigDecimal): String {
        val converted = convert(usdValue, rate)
        absurdText(converted, currency.symbol)?.let { return it }
        val rounded = converted.setScale(currency.fractionDigits, RoundingMode.HALF_UP)
        if (converted.signum() != 0 && rounded.signum() == 0) {
            return (if (converted.signum() < 0) "-" else "") +
                "<" + currency.symbol +
                if (currency.fractionDigits == 0) "1" else "0.01"
        }
        // BATCH9-DATA: sign before the symbol (see formatAmount).
        return (if (rounded.signum() < 0) "-" else "") +
            currency.symbol + groupedText(rounded.abs(), currency)
    }

    /**
     * Price shape — grouped, with the QA-021 precision policy:
     * 2dp at $0.01 and above, up to 4dp below $0.01, and the
     * pre-QA-021 6dp only for a value that would round to zero
     * at 4dp (a real price never prints as $0.00 — the G6 rule
     * formatAmount already keeps). Before QA-021 every
     * sub-dollar figure took up to 6dp, so one feed showed
     * $0.001405 and $0.681739 beside $1.84.
     */
    fun formatPrice(
        usdValue: BigDecimal,
        currency: FiatCurrency,
        rate: BigDecimal,
        // Display collapses >2 leading zeros into a subscript
        // count ($0.0₅3476); machine-readable output (CSV)
        // passes false and keeps the full plain figure.
        subscript: Boolean = true,
    ): String {
        val converted = convert(usdValue, rate)
        absurdText(converted, currency.symbol)?.let { return it }
        // DEEPTEST: sub-0.01 unit prices (memecoins) keep
        // 4 significant figures everywhere, not just detail.
        return com.bawa.wallet.market.TinyPricePolicy.format(
            usdValue, currency.symbol, rate, subscript,
        ) ?: priceText(converted, currency)
    }

    /**
     * Accessibility twin of [formatPrice]: the plain figure
     * a screen reader speaks, zeros and all up to
     * TinyPricePolicy.MAX_PLAIN_ZEROS, exact scientific
     * form past that (never a subscript count).
     */
    fun spokenPrice(usdValue: BigDecimal, currency: FiatCurrency, rate: BigDecimal): String =
        formatPrice(usdValue, currency, rate, subscript = false)

    /**
     * Compact shape for market stats: symbol + B/M/K scaling past
     * the same thresholds the USD formatter used, applied to the
     * converted value; below the K threshold it is a plain price.
     */
    fun formatCompact(usdValue: BigDecimal, currency: FiatCurrency, rate: BigDecimal): String {
        val converted = convert(usdValue, rate)
        absurdText(converted, currency.symbol)?.let { return it }
        // DEEP-FIX (DL-237): negatives fell through to the
        // plain price branch (no K/M/B scaling). Mirror the
        // sibling formatter: negate, format, re-sign.
        if (converted.signum() < 0) {
            return "-" + formatCompact(converted.negate(), currency, BigDecimal.ONE)
        }
        val thousand = BigDecimal("1000")
        val million = BigDecimal("1000000")
        val billion = BigDecimal("1000000000")
        fun scaled(divisor: BigDecimal, suffix: String): String =
            currency.symbol +
                converted.divide(divisor, 2, RoundingMode.HALF_UP).toPlainString() + suffix
        return when {
            converted >= billion -> scaled(billion, "B")
            converted >= million -> scaled(million, "M")
            converted >= thousand -> scaled(thousand, "K")
            else -> priceText(converted, currency)
        }
    }

    /**
     * G11: the stats grid's compact shape (GPT wave-2 slice §5
     * table, adopted as judged right): K/M/B/T scaling with
     * trailing zeros TRIMMED ("$45.6M", "$789K", "$1M") and
     * boundary promotion (a K value rounding to 1000.00 reads
     * as the next unit up, "$1M", never "$1000K"). Zero reads
     * "$0"; a positive sub-cent value reads "<$0.01" like
     * [formatAmount]. Deliberately separate from [formatCompact]:
     * that formatter's byte shape is S2-pinned and used across
     * the app; this one serves the stats grid only.
     */
    fun formatCompactSpec(usdValue: BigDecimal, currency: FiatCurrency, rate: BigDecimal): String {
        val converted = convert(usdValue, rate)
        absurdText(converted, currency.symbol)?.let { return it }
        if (converted.signum() == 0) return currency.symbol + "0"
        if (converted.signum() < 0) {
            return "-" + formatCompactSpec(converted.negate(), currency, BigDecimal.ONE)
        }
        if (converted < BigDecimal("0.01")) return "<" + currency.symbol + "0.01"
        if (converted < BigDecimal(1000)) return priceText(converted, currency)
        val units = listOf(
            BigDecimal("1000000000000") to "T",
            BigDecimal("1000000000") to "B",
            BigDecimal("1000000") to "M",
            BigDecimal("1000") to "K",
        )
        var idx = units.indexOfFirst { converted >= it.first }
        var scaled = converted.divide(units[idx].first, 2, RoundingMode.HALF_UP)
        if (scaled >= BigDecimal(1000) && idx > 0) {
            idx -= 1
            scaled = converted.divide(units[idx].first, 2, RoundingMode.HALF_UP)
        }
        return currency.symbol + scaled.stripTrailingZeros().toPlainString() + units[idx].second
    }

    private fun priceText(converted: BigDecimal, currency: FiatCurrency): String {
        val symbol = currency.symbol
        // QA-021: the one precision policy (see formatPrice).
        // BATCH9-DATA (DR-13c): magnitude decides precision and
        // the sign sits before the symbol — a negative tiny
        // price read "$-0.0012" (and a negative >= $0.01 price
        // took the 4dp branch its positive twin never takes).
        val magnitude = converted.abs()
        val fractionDigits = when {
            magnitude >= BigDecimal("0.01") -> currency.fractionDigits
            magnitude.setScale(4, RoundingMode.HALF_UP).signum() != 0 -> 4
            else -> 6
        }
        return (if (converted.signum() < 0) "-" else "") +
            symbol + groupedText(magnitude, currency, fractionDigits)
    }
}
