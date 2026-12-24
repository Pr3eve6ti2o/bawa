package com.bawa.wallet.swap

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * G17 (audit §1.4 W6; GPT-04 §1.5): the slippage surface's
 * pure model. Default is Auto — the fraction LI.FI is asked
 * for when the user has not chosen (the client's long-standing
 * 0.005). A custom value is a per-swap override: it lives in
 * the swap screen's state, is never persisted, and changing
 * it invalidates the held quote (the quote's minimum-received
 * was computed under the old tolerance).
 *
 * The tolerance shown in review is the one that was requested
 * — it is what determined the quote's toAmountMin. LI.FI does
 * not return a separate "effective" tolerance, and none is
 * invented here.
 */
object SlippagePolicy {

    sealed interface Choice {
        data object Auto : Choice

        /**
         * DEEP-FIX (DL-203): the invariant lives on the type.
         * parseCustomPercent enforced (0, 50%] and finite on
         * the text path (AUD-061), but Custom itself accepted
         * NaN, a negative, or >50% from any direct
         * construction — and percentText then hit the exact
         * BigDecimal.valueOf(NaN) crash AUD-061 describes.
         */
        data class Custom(val fraction: Double) : Choice {
            init {
                require(fraction.isFinite() && fraction > 0.0 && fraction <= 0.5) {
                    "custom slippage fraction must be finite and in (0, 0.5], got $fraction"
                }
            }
        }
    }

    const val AUTO_FRACTION = 0.005

    /** One-tap presets in the sheet, as percent strings. */
    val PRESET_PERCENTS = listOf("0.1", "0.5", "1.0")

    /** Custom bounds: above zero, at most 50% (a wider tolerance
     *  is not a slippage setting, it is a different trade). */
    const val MAX_CUSTOM_PERCENT = 50.0

    fun effectiveFraction(choice: Choice): Double = when (choice) {
        Choice.Auto -> AUTO_FRACTION
        is Choice.Custom -> choice.fraction
    }

    /** "0.5" for Auto, the custom value for Custom — plain
     *  percent text with no trailing zeros. */
    fun percentText(choice: Choice): String =
        BigDecimal.valueOf(effectiveFraction(choice))
            .multiply(BigDecimal(100))
            .setScale(4, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()

    fun label(choice: Choice): String = when (choice) {
        Choice.Auto -> "Auto · ${percentText(choice)}%"
        is Choice.Custom -> "${percentText(choice)}% · custom"
    }

    fun reviewText(choice: Choice): String = when (choice) {
        Choice.Auto -> "Slippage: Auto (${percentText(choice)}%)"
        is Choice.Custom -> "Slippage: ${percentText(choice)}% (custom)"
    }

    /**
     * Parses a custom percent entry ("1.5" → 0.015). Null for
     * anything unparseable or outside (0, 50].
     */
    fun parseCustomPercent(text: String): Double? {
        val pct = text.trim().toDoubleOrNull() ?: return null
        // AUD-061: "NaN" parses as a Double and NaN fails
        // BOTH bounds comparisons, so it used to pass — and
        // later crashed BigDecimal.valueOf in percentText.
        // Non-finite input is not a percent.
        if (!pct.isFinite() || pct <= 0.0 || pct > MAX_CUSTOM_PERCENT) return null
        return pct / 100.0
    }

    /** A preset percent string as a Custom choice. Routed
     *  through the parser (DL-203): no unguarded toDouble(). */
    fun preset(percentText: String): Choice =
        Choice.Custom(
            parseCustomPercent(percentText)
                ?: throw IllegalArgumentException("invalid preset percent: $percentText"),
        )
}
