package com.bawa.wallet.chains

import java.math.BigInteger

/** Hex quantity helpers for JSON-RPC values. */
object Hex {
    // DEEP-FIX (DL-096): one prefix/case/whitespace contract
    // for the whole object, matching Eip55: surrounding
    // whitespace is trimmed and both "0x" and "0X" prefixes
    // are stripped. (Before, an input Eip55 accepted threw
    // here.)
    private fun stripPrefix(hex: String): String {
        val trimmed = hex.trim()
        return when {
            trimmed.startsWith("0x") -> trimmed.substring(2)
            trimmed.startsWith("0X") -> trimmed.substring(2)
            else -> trimmed
        }
    }

    fun parseQuantity(hex: String): BigInteger {
        val clean = stripPrefix(hex).ifEmpty { "0" }
        return BigInteger(clean, 16)
    }

    fun toQuantity(value: BigInteger): String {
        // DL-099: a negative value used to encode as "0x-1",
        // an invalid JSON-RPC quantity that only failed at the
        // node — the same hardening uintWord already had
        // (AUD-041), applied here.
        require(value.signum() >= 0) { "toQuantity expects a non-negative value" }
        return "0x" + value.toString(16)
    }

    /**
     * DEEP-F03: exact narrowing. [BigInteger.toLong] silently
     * returns the low 64 bits, so an endpoint answering
     * eth_chainId with 0x10000000000000001 used to parse to 1
     * and pass chain verification for Ethereum. The exact
     * narrowing throws ArithmeticException on any value that does not fit
     * a Long — callers (RpcClient.verifyChainId / chainId /
     * blockNumber) treat that as an explicit endpoint failure,
     * never as a wrapped match.
     *
     * B0-CRASH-HARDENING: BigInteger.longValueExact is API 31
     * (minSdk 26) — [exactLong] is the same contract on every
     * API level, so no baselined NewApi error remains.
     */
    fun parseLong(hex: String): Long = exactLong(parseQuantity(hex))

    /** Exact BigInteger→Long: throws ArithmeticException when
     *  the value does not fit (bitLength excludes the sign
     *  bit, so ≤63 is exactly the Long range). */
    fun exactLong(value: BigInteger): Long {
        if (value.bitLength() > 63) {
            throw ArithmeticException("value does not fit a Long: $value")
        }
        return value.toLong()
    }

    fun bytesToHex(bytes: ByteArray): String =
        "0x" + bytes.joinToString("") { "%02x".format(it) }

    fun hexToBytes(hex: String): ByteArray {
        val clean = stripPrefix(hex)
        require(clean.length % 2 == 0) { "odd-length hex" }
        // DL-096: invalid digits fail with the same
        // IllegalArgumentException contract as the sibling
        // requires, not a bare NumberFormatException.
        require(clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "hexToBytes expects hex digits"
        }
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    /** Left-pads an address to a 32-byte ABI word (no 0x). */
    fun addressWord(address: String): String {
        // AUD-041: a longer-than-20-byte input used to pass
        // through unpadded (padStart no-ops), producing a
        // malformed calldata word instead of failing here.
        val clean = stripPrefix(address).lowercase()
        require(clean.length == 40 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
            "addressWord expects a 20-byte hex address"
        }
        return clean.padStart(64, '0')
    }

    /** Encodes a uint256 ABI word (no 0x). */
    fun uintWord(value: BigInteger): String {
        // AUD-041: a negative value encoded as "-1" padded
        // with zeros — a silently wrong word. uint256 has no
        // negatives and no values above 2^256 - 1.
        require(value.signum() >= 0 && value.bitLength() <= 256) {
            "uintWord expects a value in [0, 2^256)"
        }
        return value.toString(16).padStart(64, '0')
    }
}
