package com.bawa.wallet.chains

import org.bouncycastle.jcajce.provider.digest.Keccak

/**
 * EIP-55 mixed-case checksum encoding for EVM addresses.
 *
 * RP2-1 (audit 2026-12): the persistence layer keys every
 * contract lowercase (price keys, balance keys, poisoning
 * checks all rely on that discipline), but case-sensitive
 * consumers exist — the Trust Wallet assets repo paths are
 * checksummed and raw.githubusercontent.com honours case, so
 * an icon URL built from the DB's lowercase string 404s. The
 * fix lives at the boundary: consumers that need the
 * checksummed form derive it here, from whatever case they
 * were handed, and the DB keying is never touched.
 *
 * Pure function (Keccak-256 via the bundled BouncyCastle,
 * the same digest the signing stack uses), JVM-tested
 * against the EIP-55 specification vectors.
 */
object Eip55 {

    /**
     * The EIP-55 checksummed form of [address]. Accepts any
     * case, with or without the 0x prefix. Input that is not
     * a 40-hex-character address is returned unchanged — this
     * is a rendering boundary, not a validator, and refusing
     * or mangling a non-address string would hide bugs the
     * caller's own validation owns.
     */
    fun checksum(address: String): String {
        val hex = address.trim().removePrefix("0x").removePrefix("0X")
        if (hex.length != 40 || !hex.all { it.isHexDigit() }) return address
        val lower = hex.lowercase()
        val hash = Keccak.Digest256().digest(lower.toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it) }
        return buildString(42) {
            append("0x")
            for (i in lower.indices) {
                val c = lower[i]
                append(if (c in 'a'..'f' && hash[i] >= '8') c.uppercaseChar() else c)
            }
        }
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}
