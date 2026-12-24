package com.bawa.wallet.net

import java.math.BigDecimal

/**
 * Batch11 audit B11-02: the bounded parser for numbers a
 * remote payload carries (prices, liquidity, changes, FX
 * rates, swap USD figures, GoPlus taxes).
 *
 * [BigDecimal]'s grammar lets an 11-character string name a
 * value no arithmetic may touch: "1e100000000" parses fine,
 * then the first toPlainString() (the price cache write),
 * setScale() (the tax percent) or divide() tries to
 * materialise a hundred-million-digit integer — a crash/OOM
 * from one hostile or broken pair in an otherwise capped
 * body. PlainDecimal already closes this for typed/QR
 * amounts; remote numbers kept the raw constructor.
 *
 * Bounds are far past any real figure (BTC ~1e5, the
 * tiniest memecoin price ~1e-18, world-scale FDV ~1e15):
 * magnitude 1e-40..1e41, at most 50 significant digits, at
 * most 80 characters — so every downstream plain-string or
 * scaled form stays under ~100 characters. Anything outside
 * is malformed data and reads as absent (null), the same
 * honest-absence rule every caller already applies to an
 * unparseable field. Zero normalises to [BigDecimal.ZERO]
 * whatever exponent it arrived with ("0e-1000000" would
 * otherwise expand on toPlainString too).
 */
object RemoteDecimal {

    const val MAX_CHARS: Int = 80
    const val MAX_PRECISION: Int = 50
    const val MAX_ADJUSTED_EXPONENT: Int = 40

    fun parse(text: String?): BigDecimal? {
        if (text == null || text.isEmpty() || text.length > MAX_CHARS) return null
        val value = runCatching { BigDecimal(text) }.getOrNull() ?: return null
        if (value.signum() == 0) return BigDecimal.ZERO
        if (value.precision() > MAX_PRECISION) return null
        // Adjusted exponent: floor(log10(|value|)) — the
        // position of the most significant digit.
        val adjusted = value.precision() - value.scale() - 1
        if (adjusted > MAX_ADJUSTED_EXPONENT || adjusted < -MAX_ADJUSTED_EXPONENT) {
            return null
        }
        return value
    }
}
