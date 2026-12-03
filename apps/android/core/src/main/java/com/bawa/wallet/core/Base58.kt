package com.bawa.wallet.core

import java.math.BigInteger

/**
 * The single shared Base58 codec (C-L05, fix-audit-3 Lane C). The two
 * copies — `Validation.decodeBase58`/`encodeBase58` in this module and
 * the `decodeBase58`/`encodeBase58` pair in the app module's
 * `SolanaAddress.kt` — are deleted; both call these top-level
 * functions, as do `PaymentUri.decodeBase58ToBytes` and
 * `LiveDataHelpers.base58ToHex` (via the same import). The core module
 * cannot import from the app module, so the shared codec lives here.
 *
 * Deliberate exception, unchanged: `ExtendedKeyValidator` keeps its
 * own private decoder (L-23) — it validates untrusted extended keys
 * behind its own length pre-check and must not share this path.
 *
 * Semantics (the SolanaAddress algorithm, kept verbatim): empty input
 * is null, not an empty array (the web shared decoder's DA-116 rule);
 * leading '1's are leading zero bytes; `BigInteger.toByteArray()`'s
 * sign byte is stripped, never part of the value.
 */

/** The Bitcoin base58 alphabet (no 0, O, I, l). */
const val BASE58_ALPHABET =
    "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

/** Base58-decoded bytes, or null for an invalid input. */
fun decodeBase58(input: String): ByteArray? {
    if (input.isEmpty() || input.any { it !in BASE58_ALPHABET }) return null
    var value = BigInteger.ZERO
    for (ch in input) {
        value = value.multiply(BigInteger.valueOf(58))
            .add(BigInteger.valueOf(BASE58_ALPHABET.indexOf(ch).toLong()))
    }
    val magnitude = if (value == BigInteger.ZERO) {
        ByteArray(0)
    } else {
        val raw = value.toByteArray()
        // BigInteger.toByteArray() prepends a 0x00 sign byte when the
        // top bit is set; it is not part of the value.
        if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }
    val leadingOnes = input.takeWhile { it == '1' }.length
    return ByteArray(leadingOnes) + magnitude
}

/** Base58-encoded bytes (leading zero bytes become '1's). */
fun encodeBase58(bytes: ByteArray): String {
    val leadingZeros = bytes.takeWhile { it == 0.toByte() }.count()
    var value = BigInteger(1, bytes)
    val chars = StringBuilder()
    while (value > BigInteger.ZERO) {
        val (quotient, remainder) = value.divideAndRemainder(BigInteger.valueOf(58))
        chars.append(BASE58_ALPHABET[remainder.toInt()])
        value = quotient
    }
    repeat(leadingZeros) { chars.append('1') }
    return chars.reverse().toString()
}
