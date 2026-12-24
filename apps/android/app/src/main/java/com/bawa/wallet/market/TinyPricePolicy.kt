package com.bawa.wallet.market

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * DEEPTEST D: unit-price formatting for small / newest
 * memecoins (PEPE, SHIB, BONK, pump.fun launches).
 *
 * The general price formatter caps fraction digits (2dp at
 * $0.01+, 4dp below, 6dp only to avoid a false $0.00), which
 * destroys exactly these prices: PEPE $0.000003489 printed
 * $0.000003, BONK $0.00000179 and a pump.fun launch at
 * $0.000001623 both printed $0.000002, and anything under
 * $0.0000005 printed $0.00 — a real price dressed as zero.
 *
 * This policy owns only the sub-$0.01 unit-price leg: four
 * significant figures, trailing zeros stripped so no precision
 * is invented beyond the rounding. At or above $0.01 — and
 * for a non-positive value, which is not a price at all — it
 * returns null and the caller keeps its existing formatter /
 * honest no-price state. The threshold applies to the
 * CONVERTED value, so a price that is tiny in USD but not in
 * the display currency (INR) keeps the display currency's
 * normal shape.
 *
 * ZERO-COUNT NOTATION (Bawa, 16 Dec 2026): when more
 * than two zeros sit between the decimal point and the first
 * significant digit, the zeros collapse into a subscript
 * count — $0.000003476 reads $0.0₅3476, where ₅ is the count
 * of zeros after the decimal point before the 3. Two zeros
 * or fewer stay plain ($0.002458). The subscript is display
 * only: [spoken] returns the full plain figure for
 * accessibility (past [MAX_PLAIN_ZEROS] zeros it returns
 * the exact short scientific form instead — see [spoken]),
 * and machine-readable output (CSV) opts out via
 * subscript = false.
 */
object TinyPricePolicy {

    /** Significant figures kept for a sub-$0.01 unit price. */
    const val SIGNIFICANT_FIGURES: Int = 4

    /** Converted values below this take the tiny-price shape. */
    val THRESHOLD: BigDecimal = BigDecimal("0.01")

    /** True when [usdPrice] converts to a positive sub-threshold value. */
    fun isTiny(usdPrice: BigDecimal, rate: BigDecimal): Boolean {
        // RETEST10H: both legs must be positive on their
        // own — a negative price times a negative (corrupt)
        // FX rate used to format as a real positive price.
        if (usdPrice.signum() <= 0 || rate.signum() <= 0) return false
        val converted = usdPrice.multiply(rate)
        return converted.signum() > 0 && converted < THRESHOLD
    }

    /** Zeros after the decimal point above this count collapse. */
    const val ZERO_COUNT_THRESHOLD: Int = 2

    private val SUBSCRIPT_DIGITS = charArrayOf(
        '₀', '₁', '₂', '₃', '₄', '₅', '₆', '₇', '₈', '₉',
    )

    /** The rounded converted value, or null when not owned. */
    private fun rounded(usdPrice: BigDecimal, rate: BigDecimal): BigDecimal? {
        if (!isTiny(usdPrice, rate)) return null
        return usdPrice.multiply(rate)
            .round(MathContext(SIGNIFICANT_FIGURES, RoundingMode.HALF_UP))
            .stripTrailingZeros()
    }

    /**
     * The tiny-price string, or null when this policy does not
     * own the value (see class doc). With [subscript] (the
     * display default) more than two leading zeros collapse
     * into a subscript count: $0.000003476 → $0.0₅3476.
     * Rounding is applied BEFORE counting, so the count always
     * describes the figure actually shown — a value that
     * rounds up across a power of ten (0.0000099999 → 0.00001)
     * counts its shown zeros (4), never the raw input's.
     */
    fun format(
        usdPrice: BigDecimal,
        symbol: String,
        rate: BigDecimal,
        subscript: Boolean = true,
    ): String? {
        val rounded = rounded(usdPrice, rate) ?: return null
        // Rounding can only reach the threshold from just below
        // it (0.0099999 -> 0.01); that plain shape is honest.
        // RETEST10H: never expand an absurd exponent into a
        // plain string — a feed price of 1e-1000000 made
        // toPlainString build a million-character string on
        // every row render. The rounded value carries at
        // most 4 significant digits, so the zero count and
        // digits come from its scale/unscaled value directly.
        val zeros = rounded.scale() - rounded.precision()
        if (zeros > MAX_PLAIN_ZEROS) {
            val digits = rounded.unscaledValue().abs().toString()
            return if (subscript) {
                val count = zeros.toString()
                    .map { SUBSCRIPT_DIGITS[it - '0'] }
                    .joinToString("")
                symbol + "0.0" + count + digits
            } else {
                // Machine-readable/spoken opt-out: scientific
                // form stays short and exact at any exponent.
                symbol + rounded.toString()
            }
        }
        val plain = rounded.toPlainString()
        if (!subscript) return symbol + plain
        return symbol + collapseZeros(plain)
    }

    /** Zeros beyond this never expand into a plain string. */
    const val MAX_PLAIN_ZEROS: Int = 40

    /**
     * The figure for accessibility — never a subscript
     * count. Up to [MAX_PLAIN_ZEROS] leading zeros it is
     * the full plain figure, every zero spoken. Past that
     * (F-05) it is the exact short scientific form
     * ("$1E-42"): speaking 41+ zeros is neither usable nor
     * safe to expand, and the scientific form stays exact.
     * Null exactly when [format] is null.
     */
    fun spoken(usdPrice: BigDecimal, symbol: String, rate: BigDecimal): String? =
        format(usdPrice, symbol, rate, subscript = false)

    /**
     * "0.000003476" → "0.0₅3476"; "0.002458" (two zeros) and
     * anything at/above 0.01 stay plain. The subscript counts
     * ALL zeros between the decimal point and the first
     * significant digit, including the one zero that remains
     * visible after the point.
     */
    fun collapseZeros(plain: String): String {
        if (!plain.startsWith("0.")) return plain
        val fraction = plain.substring(2)
        val zeros = fraction.takeWhile { it == '0' }.length
        if (zeros <= ZERO_COUNT_THRESHOLD) return plain
        val significant = fraction.substring(zeros)
        if (significant.isEmpty()) return plain
        val count = zeros.toString()
            .map { SUBSCRIPT_DIGITS[it - '0'] }
            .joinToString("")
        return "0.0" + count + significant
    }
}
