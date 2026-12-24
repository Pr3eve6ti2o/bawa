package com.bawa.wallet.engine

/**
 * Minimal Bech32 encoder (BIP-173) for native-segwit addresses.
 * Needed because WalletCore 4.8.4's AnyAddress(publicKey, BITCOIN)
 * aborts natively (SIGABRT in nativeCreateWithPublicKey, found by
 * the B24 instrumented test) — the BIP-84 address is therefore
 * encoded here from the key's HASH160, cross-checked on-device
 * against WalletCore's own getAddressForCoin for index 0.
 */
object Bech32 {

    private const val CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    /** Encodes a witness program: hrp + version 0 + program. */
    fun encodeSegwit(hrp: String, program: ByteArray): String {
        // DEEP-FIX (DL-127): BIP-173 — a version-0 witness
        // program is exactly 20 or 32 bytes; any other length
        // produced an address no wallet would recognise as
        // segwit v0.
        require(program.size == 20 || program.size == 32) {
            "a version-0 witness program is 20 or 32 bytes, got ${program.size}"
        }
        val data = mutableListOf(0) // witness version 0
        data += convertBits(program, 8, 5, pad = true)
        return encode(hrp, data)
    }

    /**
     * R6 (UPSTREAM-DATA Batch 4d): plain Bech32 (BIP-173) for
     * an arbitrary-length payload with NO witness version —
     * the Cardano address form (CIP-19: bech32("addr",
     * header || key hashes)). Unlike [encodeBech32] the
     * payload is not fixed at 20 bytes.
     */
    fun encodePayload(hrp: String, payload: ByteArray): String {
        require(payload.isNotEmpty()) { "a Bech32 payload must not be empty" }
        return encode(hrp, convertBits(payload, 8, 5, pad = true))
    }

    /**
     * R1 (UPSTREAM-DATA Batch 4a): plain Bech32 (BIP-173) for a
     * 20-byte payload with NO witness version — the Cosmos
     * address form (bech32(hrp, HASH160)). Unlike
     * [encodeSegwit] there is no version nibble in the data
     * part: the payload converts 8-bit → 5-bit directly.
     */
    fun encodeBech32(hrp: String, payload20: ByteArray): String {
        require(payload20.size == 20) {
            "a Cosmos bech32 payload is a 20-byte HASH160, got ${payload20.size}"
        }
        return encode(hrp, convertBits(payload20, 8, 5, pad = true))
    }

    /**
     * R1: decodes a Bech32 string to its (hrp, payload bytes),
     * or null when the checksum fails, the case is mixed, or
     * the 5-bit → 8-bit conversion leaves a non-zero tail.
     * Accepts the Bech32 constant (polymod 1) only — a
     * Bech32m string (0x2bc830a3) is a different encoding and
     * is not a Cosmos address. The payload is returned raw;
     * callers interpret it (a Cosmos address payload is
     * exactly 20 bytes).
     *
     * The [maxLength] default 90 is the BIP-173 bound (the
     * Bitcoin segwit / Cosmos rule). Cardano's CIP-19
     * addresses are longer — a base address is 103 chars —
     * so the Cardano decoder passes its own bound.
     */
    fun decodeBech32(address: String, maxLength: Int = 90): Pair<String, ByteArray>? {
        val text = address.trim()
        if (text.length !in 8..maxLength) return null
        if (text != text.lowercase() && text != text.uppercase()) return null
        val lower = text.lowercase()
        val separator = lower.lastIndexOf('1')
        if (separator < 1 || separator + 7 > lower.length) return null
        val hrp = lower.substring(0, separator)
        if (hrp.any { it.code !in 33..126 }) return null
        val data = lower.substring(separator + 1)
        if (data.any { it !in CHARSET }) return null
        val values = hrpExpand(hrp) + data.map { CHARSET.indexOf(it) }
        if (polymod(values) != 1) return null
        // convertBits throws on a non-zero tail (its strict
        // pad=false rule) — a malformed payload is a null
        // decode, never an exception to the caller.
        val payload = runCatching {
            convertBits(
                data.dropLast(6).map { CHARSET.indexOf(it).toByte() }.toByteArray(),
                5, 8, pad = false,
            )
        }.getOrNull() ?: return null
        return hrp to payload.map { it.toByte() }.toByteArray()
    }

    fun encode(hrp: String, data: List<Int>): String {
        val checksum = createChecksum(hrp, data)
        val combined = data + checksum
        return buildString {
            append(hrp)
            append('1')
            combined.forEach { append(CHARSET[it]) }
        }
    }

    /**
     * Whether [address] is a syntactically valid Bech32 or
     * Bech32m string with a valid checksum. Mixed-case strings
     * are invalid, as BIP-173 requires. This validates the
     * encoding only; it does not interpret the witness version
     * or program.
     */
    fun isValidBech32(address: String): Boolean {
        if (address.length !in 8..90) return false
        if (address != address.lowercase() && address != address.uppercase()) return false
        val lower = address.lowercase()
        val separator = lower.lastIndexOf('1')
        if (separator < 1 || separator + 7 > lower.length) return false
        val hrp = lower.substring(0, separator)
        if (hrp.any { it.code !in 33..126 }) return false
        val data = lower.substring(separator + 1)
        if (data.any { it !in CHARSET }) return false
        val values = hrpExpand(hrp) + data.map { CHARSET.indexOf(it) }
        val result = polymod(values)
        return result == 1 || result == 0x2bc830a3
    }

    private fun hrpExpand(hrp: String): List<Int> {
        val out = mutableListOf<Int>()
        for (c in hrp) out += c.code shr 5
        out += 0
        for (c in hrp) out += c.code and 31
        return out
    }

    private fun polymod(values: List<Int>): Int {
        var chk = 1
        val generators = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
        for (v in values) {
            val top = chk shr 25
            chk = ((chk and 0x1ffffff) shl 5) xor v
            for (i in 0 until 5) {
                if ((top shr i) and 1 == 1) chk = chk xor generators[i]
            }
        }
        return chk
    }

    private fun createChecksum(hrp: String, data: List<Int>): List<Int> {
        val values = hrpExpand(hrp) + data + List(6) { 0 }
        val polymod = polymod(values) xor 1
        return (0 until 6).map { (polymod shr (5 * (5 - it))) and 31 }
    }

    private fun convertBits(data: ByteArray, from: Int, to: Int, pad: Boolean): List<Int> {
        var acc = 0
        var bits = 0
        val out = mutableListOf<Int>()
        val maxv = (1 shl to) - 1
        for (b in data) {
            acc = (acc shl from) or (b.toInt() and 0xff)
            bits += from
            while (bits >= to) {
                bits -= to
                out += (acc shr bits) and maxv
            }
        }
        if (pad) {
            if (bits > 0) out += (acc shl (to - bits)) and maxv
        } else {
            // DL-127: without padding, leftover bits must be a
            // short all-zero tail — non-zero dropped bits are
            // invalid input, never silently discarded data.
            require(bits < from && ((acc shl (to - bits)) and maxv) == 0) {
                "invalid incomplete group in convertBits"
            }
        }
        return out
    }
}
