package com.bawa.wallet.qr

import java.math.BigDecimal

/**
 * RETEST10H functional deepening: the one plain-decimal gate
 * for amounts a human typed, pasted, or a payment link
 * carried. [BigDecimal]'s own grammar is wider than any
 * amount field: it accepts scientific notation ("1e3" reads
 * as 1000 — the Kotest property run flagged parseAmount
 * accepting it), a leading "+", and non-ASCII digits via
 * Character.digit. Worse, "1e1000000" is a 10-character
 * string that expands into a million-digit integer the
 * moment anything calls toBigIntegerExact/movePointRight on
 * it — a paste/QR denial-of-service on the send form.
 *
 * Plain shape only: ASCII digits, at most one dot, at least
 * one digit ("1", "1.", "1.5", ".5", "0.000001"), length
 * capped far beyond any real amount (a 36-decimal token's
 * full uint256 balance prints in ~115 chars). Signs are the
 * caller's business: amounts here are unsigned, so "-1" and
 * "+1" both refuse. EIP-681's value field is the one place
 * scientific notation is standard; PaymentUri bounds that
 * separately instead of using this gate.
 */
object PlainDecimal {

    /** Hard cap on amount text length (see class doc). */
    const val MAX_CHARS: Int = 128

    private val PLAIN = Regex("""^(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)$""")

    /** The parsed value, or null when [text] is not plain. */
    fun parse(text: String): BigDecimal? {
        val clean = text.trim()
        if (clean.isEmpty() || clean.length > MAX_CHARS) return null
        if (!PLAIN.matches(clean)) return null
        return runCatching { BigDecimal(clean) }.getOrNull()
    }

    /** True when [text] is a plain unsigned decimal. */
    fun isPlain(text: String): Boolean = parse(text) != null
}
