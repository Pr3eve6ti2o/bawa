package com.bawa.wallet.core

import java.security.MessageDigest

/**
 * Address + extended-key validation. Mirrors the reference tooling
 * (derive.js / docs 14 §2) exactly: same private-version set, same
 * 200-char xpub limit, same index range, same redaction-adjacent rules.
 * Validation never proves an address belongs to the intended account —
 * enrolment must establish that separately.
 */
object Validation {
    const val B58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /** The 8-entry private-version set from derive.js (hex, lowercase). */
    val PRIVATE_VERSIONS = setOf(
        "0488ade4", "049d7878", "04b2430c", "0295b005",
        "02aa7a99", "04358394", "044a4e28", "045f18bc",
    )

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun doubleSha256(data: ByteArray): ByteArray = sha256(sha256(data))

    /** Base58 decode; null on any non-alphabet character. */
    fun decodeBase58(s: String): ByteArray? {
        var n = java.math.BigInteger.ZERO
        val fiftyEight = java.math.BigInteger.valueOf(58)
        for (ch in s) {
            val v = B58_ALPHABET.indexOf(ch)
            if (v < 0) return null
            n = n.multiply(fiftyEight).add(java.math.BigInteger.valueOf(v.toLong()))
        }
        var hex = if (n == java.math.BigInteger.ZERO) "" else n.toString(16)
        if (hex.length % 2 == 1) hex = "0$hex"
        val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        var leadingOnes = 0
        while (leadingOnes < s.length && s[leadingOnes] == '1') leadingOnes++
        return ByteArray(leadingOnes) + bytes
    }

    fun encodeBase58(data: ByteArray): String {
        var n = java.math.BigInteger(1, data)
        val fiftyEight = java.math.BigInteger.valueOf(58)
        val sb = StringBuilder()
        while (n > java.math.BigInteger.ZERO) {
            val (q, r) = n.divideAndRemainder(fiftyEight)
            sb.append(B58_ALPHABET[r.toInt()])
            n = q
        }
        var leadingZeros = 0
        while (leadingZeros < data.size && data[leadingZeros] == 0.toByte()) leadingZeros++
        repeat(leadingZeros) { sb.append('1') }
        return sb.reverse().toString()
    }

    /** True when [s] is a recognised checksummed private extended key. */
    fun isPrivateExtendedKey(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty()) return false
        val buf = decodeBase58(t) ?: return false
        if (buf.size < 8) return false
        val payload = buf.copyOfRange(0, buf.size - 4)
        val checksum = buf.copyOfRange(buf.size - 4, buf.size)
        if (!doubleSha256(payload).copyOfRange(0, 4).contentEquals(checksum)) return false
        val version = buf.copyOfRange(0, 4).joinToString("") { "%02x".format(it) }
        return version in PRIVATE_VERSIONS
    }

    /** Typed xpub gate: length, emptiness, private-key rejection. */
    fun checkXpub(xpub: String): Result<Unit> {
        if (xpub.length > DerivationPolicy.MAX_XPUB_LENGTH) {
            return Result.failure(EngineError.XpubTooLong("xpub exceeds ${DerivationPolicy.MAX_XPUB_LENGTH} chars"))
        }
        val t = xpub.trim()
        if (t.isEmpty()) return Result.failure(EngineError.EmptyXpub("xpub is empty"))
        if (isPrivateExtendedKey(t)) {
            return Result.failure(EngineError.PrivateExtendedKey("private extended keys are rejected"))
        }
        return Result.success(Unit)
    }

    // ---- Bech32 (BIP-173) for BTC native SegWit ----

    private const val BECH32_CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    private fun bech32Polymod(values: IntArray): Int {
        val generator = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
        var chk = 1
        for (v in values) {
            val top = chk ushr 25
            chk = (chk and 0x1ffffff) shl 5 xor v
            for (i in 0 until 5) {
                if ((top shr i) and 1 == 1) chk = chk xor generator[i]
            }
        }
        return chk
    }

    private fun bech32HrpExpand(hrp: String): IntArray {
        val out = IntArray(hrp.length * 2 + 1)
        for (i in hrp.indices) {
            out[i] = hrp[i].code shr 5
            out[i + hrp.length + 1] = hrp[i].code and 31
        }
        out[hrp.length] = 0
        return out
    }

    /**
     * Bech32 (BIP-173, witness v0) / Bech32m (BIP-350, witness v1)
     * checksum verification. Returns Triple(hrp, witness version,
     * program groups) when the checksum verifies, null otherwise.
     * Does NOT judge the program shape — callers decide which shapes
     * they accept. Split out of isValidBtcSegwit (1E-F51 follow-up):
     * network classification needs the checksum, not the shape.
     */
    private fun bech32Verified(address: String): Triple<String, Int, Int>? {
        val lower = address.lowercase()
        if (address != lower && address != address.uppercase()) return null // mixed case forbidden
        val pos = lower.lastIndexOf('1')
        if (pos < 1) return null
        val hrp = lower.substring(0, pos)
        if (hrp != "bc" && hrp != "tb") return null
        val dataPart = lower.substring(pos + 1)
        if (dataPart.length < 8 || dataPart.length > 90) return null
        val values = IntArray(dataPart.length)
        for (i in dataPart.indices) {
            val v = BECH32_CHARSET.indexOf(dataPart[i])
            if (v < 0) return null
            values[i] = v
        }
        val version = values[0]
        val expectedPolymod = when (version) {
            0 -> 1
            1 -> 0x2bc830a3
            else -> return null
        }
        val combined = bech32HrpExpand(hrp) + values
        if (bech32Polymod(combined) != expectedPolymod) return null
        return Triple(hrp, version, dataPart.length - 7) // minus version + 6-char checksum
    }

    /**
     * Bech32 (BIP-173, witness v0) and Bech32m (BIP-350, witness v1
     * taproot) verification for bc1q/tb1q/bc1p/tb1p addresses. Witness
     * v0 uses the Bech32 checksum (polymod 1) with a 20- or 32-byte
     * program; v1 (taproot) uses Bech32m (polymod 0x2bc830a3) with a
     * 32-byte program. Any other witness version is rejected.
     * (5-bit groups: v0 20 bytes -> 32 groups, 32 bytes -> 52 groups;
     * v1 (taproot) is always a 32-byte program -> 52 groups.)
     */
    fun isValidBtcSegwit(address: String): Boolean {
        val (_, version, programBits) = bech32Verified(address) ?: return false
        return when (version) {
            0 -> programBits == 32 || programBits == 52
            1 -> programBits == 52
            else -> false
        }
    }

    /**
     * Network of a checksummed bech32/bech32m address: "mainnet" for
     * bc1, "testnet4" for tb1, null otherwise. Unlike isValidBtcSegwit
     * this does NOT restrict the witness program to the shapes this
     * wallet derives (20/32 bytes) — a checksummed address with an
     * unusual program is still on its hrp's network, and the payload
     * network guard only needs the network. The program must still be
     * in the BIP-141 range (2–40 bytes, i.e. 4–64 groups). This
     * matters in practice: the PayloadBinding fixtures BTC_RECIPIENT /
     * BTC_TESTNET are checksummed but encode 21-byte programs, so the
     * shape check rejects them while the network check accepts them.
     */
    fun btcSegwitNetwork(address: String): String? {
        val (hrp, _, programBits) = bech32Verified(address) ?: return null
        if (programBits < 4 || programBits > 64) return null
        return if (hrp == "tb") "testnet4" else "mainnet"
    }

    /** Base58Check P2PKH (0x00) / P2SH (0x05) with a valid checksum. */
    fun isValidBtcBase58(address: String): Boolean {
        val decoded = decodeBase58(address) ?: return false
        if (decoded.size != 25) return false
        if (decoded[0] != 0x00.toByte() && decoded[0] != 0x05.toByte()) return false
        val payload = decoded.copyOfRange(0, 21)
        val checksum = decoded.copyOfRange(21, 25)
        return doubleSha256(payload).copyOfRange(0, 4).contentEquals(checksum)
    }

    /**
     * Base58Check version byte of a checksummed 25-byte address, or
     * null when the string is not one. The caller maps the version:
     * 0x00/0x05 mainnet (P2PKH/P2SH), 0x6f/0xc4 testnet (P2PKH/P2SH).
     * A bare prefix check is not enough — any garbage starting with
     * m, n or 2 would otherwise classify as testnet (1E-F51 follow-up).
     */
    fun btcBase58Version(address: String): Int? {
        val decoded = decodeBase58(address) ?: return null
        if (decoded.size != 25) return null
        val payload = decoded.copyOfRange(0, 21)
        val checksum = decoded.copyOfRange(21, 25)
        if (!doubleSha256(payload).copyOfRange(0, 4).contentEquals(checksum)) return null
        return decoded[0].toInt() and 0xff
    }

    /**
     * Any mainnet BTC address form this wallet derives: P2PKH (1...),
     * P2SH (3...) or segwit bech32 (bc1q...). The segwit-only check
     * below was correct while the wallet derived zpub only; with
     * version-aware derivation (Phase 4, F1) the other two forms are
     * real deposit addresses and must validate.
     */
    fun isValidBtc(address: String): Boolean =
        isValidBtcSegwit(address) || isValidBtcBase58(address)

    /** EIP-55 checksum validation (all-lowercase / all-uppercase pass as unchecksummed). */
    fun isValidEth(address: String): Boolean {
        if (!address.startsWith("0x") || address.length != 42) return false
        val hex = address.substring(2)
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return false
        if (hex == hex.lowercase() || hex == hex.uppercase()) return true
        val hash = Keccak.digestHex(hex.lowercase())
        for (i in hex.indices) {
            val c = hex[i]
            if (c in 'a'..'f' || c in 'A'..'F') {
                val shouldUpper = hash[i].digitToInt(16) >= 8
                if (shouldUpper != c.isUpperCase()) return false
            }
        }
        return true
    }

    /** TRON Base58Check: version 0x41, 21-byte payload, valid checksum. */
    fun isValidTrx(address: String): Boolean {
        val decoded = decodeBase58(address) ?: return false
        if (decoded.size != 25) return false
        if (decoded[0] != 0x41.toByte()) return false
        val payload = decoded.copyOfRange(0, 21)
        val checksum = decoded.copyOfRange(21, 25)
        return doubleSha256(payload).copyOfRange(0, 4).contentEquals(checksum)
    }

    /**
     * TON friendly address: 48-char base64url, CRC16 (poly 0x1021,
     * init 0) over 34 bytes. Byte 0 is the flags/tag byte and must be
     * one of 0x11 (bounceable mainnet), 0x51 (non-bounceable mainnet),
     * 0x91 (bounceable testnet), 0xD1 (non-bounceable testnet); byte 1
     * is the workchain and must be 0x00 or 0xFF (-1).
     */
    fun isValidTonFriendly(address: String): Boolean {
        if (address.length != 48) return false
        val raw = try {
            java.util.Base64.getUrlDecoder().decode(address)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (raw.size != 36) return false
        val flags = raw[0].toInt() and 0xff
        if (flags != 0x11 && flags != 0x51 && flags != 0x91 && flags != 0xD1) return false
        val workchain = raw[1].toInt() and 0xff
        if (workchain != 0x00 && workchain != 0xFF) return false
        var crc = 0
        for (i in 0 until 34) {
            crc = crc xor (raw[i].toInt() and 0xff shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xffff
            }
        }
        val stored = ((raw[34].toInt() and 0xff) shl 8) or (raw[35].toInt() and 0xff)
        return crc == stored
    }

    /** TON raw form "workchain:hex" (64 hex chars). */
    fun isValidTonRaw(address: String): Boolean {
        val parts = address.split(":")
        if (parts.size != 2) return false
        val wc = parts[0].toIntOrNull() ?: return false
        if (wc != 0 && wc != -1) return false
        val hex = parts[1]
        return hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }

    fun isValidTon(address: String): Boolean =
        isValidTonFriendly(address) || isValidTonRaw(address)

    fun isValidAddress(chain: Chain, address: String): Boolean = when (chain) {
        Chain.BTC -> isValidBtc(address)
        Chain.ETH -> isValidEth(address)
        Chain.TRX -> isValidTrx(address)
        Chain.TON -> isValidTon(address)
    }
}
