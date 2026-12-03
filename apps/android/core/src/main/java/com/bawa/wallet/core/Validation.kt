package com.bawa.wallet.core

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Address + extended-key validation. Mirrors the reference tooling
 * (derive.js / docs 14 §2) exactly: same private-version set, same
 * 200-char xpub limit, same index range, same redaction-adjacent rules.
 * Validation never proves an address belongs to the intended account —
 * enrolment must establish that separately.
 */
object Validation {
    // Merge note: kept for decodeExtendedKey82 below (1E-F07) — Lane C C-L05
    // deleted the member decode/encode copies in favour of the shared top-level
    // codec in Base58.kt, but this alphabet is still the one the 82-byte decoder uses.
    const val B58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /** The 8-entry private-version set from derive.js (hex, lowercase). */
    val PRIVATE_VERSIONS = setOf(
        "0488ade4", "049d7878", "04b2430c", "0295b005",
        "02aa7a99", "04358394", "044a4e28", "045f18bc",
    )

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun doubleSha256(data: ByteArray): ByteArray = sha256(sha256(data))

    /**
     * True when [s] is a recognised checksummed private extended key.
     * A false result is NOT proof the input is public: malformed
     * input, including a bad checksum, also returns false. Callers
     * must use checkXpub before passing any extended key to Core.
     */
    fun isPrivateExtendedKey(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty()) return false
        val decoded = decodeExtendedKey82(t) ?: return false
        if (!extendedKeyChecksumValid(decoded)) return false
        return isPrivateDecodedKey(decoded, extendedKeyVersion(decoded))
    }

    /**
     * Typed xpub gate: length, emptiness, private-key rejection.
     * 1E-F07: this used to be only those three checks, so any
     * non-empty ≤200-char string that was not a private key passed —
     * including garbage that is not an extended key at all. It now
     * mirrors the app-side ExtendedKeyValidator and
     * tools/hdwallet-gen/extended-key.js: the input must decode to
     * exactly 82 bytes with a valid Base58Check checksum, must not be
     * private, must carry a compressed public-key point (0x02/0x03
     * marker, x below the secp256k1 prime, x^3+7 a quadratic residue),
     * and a depth-0 key must have zero fingerprint and child number.
     */
    fun checkXpub(xpub: String): Result<Unit> {
        if (xpub.length > DerivationPolicy.MAX_XPUB_LENGTH) {
            return Result.failure(EngineError.XpubTooLong("xpub exceeds ${DerivationPolicy.MAX_XPUB_LENGTH} chars"))
        }
        val t = xpub.trim()
        if (t.isEmpty()) return Result.failure(EngineError.EmptyXpub("xpub is empty"))
        return validateExtendedKeyStructure(t).map {}
    }

    /**
     * Chain-aware xpub gate: [checkXpub] plus the per-chain public
     * version allow-list, mirroring ExtendedKeyValidator (BTC accepts
     * xpub/ypub/zpub — the engine derives version-aware addresses —
     * ETH/TRX accept xpub only; TON has no xpub, so no extended key
     * is valid for it).
     */
    fun checkXpub(xpub: String, chain: Chain): Result<Unit> {
        val base = checkXpub(xpub)
        if (base.isFailure) return base
        val decoded = decodeExtendedKey82(xpub.trim())
            ?: return Result.failure(EngineError.MalformedXpub("extended key must decode to exactly 82 bytes"))
        val version = extendedKeyVersion(decoded)
        val allowed = when (chain) {
            Chain.BTC -> version == "0488b21e" || version == "049d7cb2" || version == "04b24746"
            Chain.ETH, Chain.TRX -> version == "0488b21e"
            Chain.TON -> false
        }
        if (!allowed) {
            return Result.failure(EngineError.MalformedXpub("extended key version $version is not allowed for ${chain.name.lowercase()}"))
        }
        return Result.success(Unit)
    }

    /**
     * Account-level gate: [checkXpub] for the chain plus the
     * account-0 input contract (depth 3, child number 0x80000000),
     * mirroring tools/hdwallet-gen/extended-key.js validateAccountKey
     * (T45). Every derivation caller derives account 0 on a fixed
     * path, so a key at any other depth or account would silently
     * derive under the wrong path and return plausible addresses
     * that are not the caller's wallet addresses.
     */
    fun validateAccountKey(xpub: String, chain: Chain): Result<Unit> {
        val base = checkXpub(xpub, chain)
        if (base.isFailure) return base
        val decoded = decodeExtendedKey82(xpub.trim())
            ?: return Result.failure(EngineError.MalformedXpub("extended key must decode to exactly 82 bytes"))
        if (decoded[4] != 3.toByte() || readUInt32BE(decoded, 9) != 0x80000000L) {
            return Result.failure(EngineError.MalformedXpub("extended key must be an account-level key (depth 3, account 0)"))
        }
        return Result.success(Unit)
    }

    // ---- Extended-key structure (shared by the gates above) ----------

    private const val EXTENDED_KEY_DECODED_LENGTH = 82
    private const val EXTENDED_KEY_PAYLOAD_LENGTH = 78
    private const val KEY_DATA_OFFSET = 45

    private val FIELD_PRIME = BigInteger.ONE.shiftLeft(256)
        .subtract(BigInteger.ONE.shiftLeft(32))
        .subtract(BigInteger.valueOf(977L))
    private val LEGENDRE_EXPONENT = FIELD_PRIME.subtract(BigInteger.ONE).shiftRight(1)

    /** Fixed 82-byte Base58 decode; null unless the decoded length is exactly 82. */
    private fun decodeExtendedKey82(input: String): ByteArray? {
        val decoded = ByteArray(EXTENDED_KEY_DECODED_LENGTH)
        var leadingZeroes = 0
        while (leadingZeroes < input.length && input[leadingZeroes] == '1') {
            leadingZeroes++
            if (leadingZeroes > EXTENDED_KEY_DECODED_LENGTH) return null
        }
        for (character in input) {
            val carry0 = B58_ALPHABET.indexOf(character)
            if (carry0 < 0) return null
            var carry = carry0
            for (i in decoded.lastIndex downTo 0) {
                val value = (decoded[i].toInt() and 0xff) * 58 + carry
                decoded[i] = value.toByte()
                carry = value ushr 8
            }
            if (carry != 0) return null
        }
        var firstNonZero = 0
        while (firstNonZero < decoded.size && decoded[firstNonZero] == 0.toByte()) {
            firstNonZero++
        }
        val significantLength = decoded.size - firstNonZero
        if (leadingZeroes + significantLength != EXTENDED_KEY_DECODED_LENGTH) return null
        return decoded
    }

    private fun extendedKeyChecksumValid(decoded: ByteArray): Boolean {
        val payload = decoded.copyOfRange(0, EXTENDED_KEY_PAYLOAD_LENGTH)
        val checksum = decoded.copyOfRange(EXTENDED_KEY_PAYLOAD_LENGTH, EXTENDED_KEY_DECODED_LENGTH)
        return doubleSha256(payload).copyOfRange(0, 4).contentEquals(checksum)
    }

    private fun extendedKeyVersion(decoded: ByteArray): String =
        decoded.copyOfRange(0, 4).joinToString("") { "%02x".format(it) }

    private fun readUInt32BE(decoded: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) {
            value = (value shl 8) or (decoded[offset + i].toInt() and 0xff).toLong()
        }
        return value
    }

    /**
     * Private iff the key-data marker byte is 0x00 OR the version is
     * a private version. The marker catches a private payload hiding
     * under a public version (1E-F07); the version catches a private
     * version with a forged marker.
     */
    private fun isPrivateDecodedKey(decoded: ByteArray, version: String): Boolean =
        decoded[KEY_DATA_OFFSET] == 0.toByte() || version in PRIVATE_VERSIONS

    /** Compressed-point check: 0x02/0x03 marker, x below the prime, x^3+7 a quadratic residue. */
    private fun isValidPoint(decoded: ByteArray): Boolean {
        val prefix = decoded[KEY_DATA_OFFSET].toInt() and 0xff
        if (prefix != 0x02 && prefix != 0x03) return false
        val x = BigInteger(1, decoded.copyOfRange(KEY_DATA_OFFSET + 1, EXTENDED_KEY_PAYLOAD_LENGTH))
        if (x >= FIELD_PRIME) return false
        val ySquared = x.modPow(BigInteger.valueOf(3L), FIELD_PRIME)
            .add(BigInteger.valueOf(7L))
            .mod(FIELD_PRIME)
        return ySquared.modPow(LEGENDRE_EXPONENT, FIELD_PRIME) == BigInteger.ONE
    }

    /** Structure checks shared by checkXpub/isPrivateExtendedKey: decode, checksum, private, point, depth-0 metadata. */
    private fun validateExtendedKeyStructure(t: String): Result<ByteArray> {
        val decoded = decodeExtendedKey82(t)
            ?: return Result.failure(EngineError.MalformedXpub("extended key must decode to exactly 82 bytes"))
        if (!extendedKeyChecksumValid(decoded)) {
            return Result.failure(EngineError.MalformedXpub("extended key checksum verification failed"))
        }
        if (isPrivateDecodedKey(decoded, extendedKeyVersion(decoded))) {
            return Result.failure(EngineError.PrivateExtendedKey("private extended keys are rejected"))
        }
        if (!isValidPoint(decoded)) {
            return Result.failure(EngineError.MalformedXpub("extended key contains an invalid secp256k1 public key point"))
        }
        if (decoded[4] == 0.toByte() && decoded.copyOfRange(5, 13).any { it != 0.toByte() }) {
            return Result.failure(EngineError.MalformedXpub("depth-0 extended key must have zero fingerprint and child number"))
        }
        return Result.success(decoded)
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
     * Solana address: base58, exactly 32 bytes — the same check as
     * the web's shared decodeBase58 32-byte check. No checksum
     * exists in a Solana address; length + alphabet is the check.
     */
    fun isValidSolana(address: String): Boolean {
        val decoded = decodeBase58(address) ?: return false
        return decoded.size == 32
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

    /**
     * TON friendly address decoded: (network, workchain), or null when
     * the address is not a valid friendly address. Mainnet flags are
     * 0x11/0x51, testnet flags 0x91/0xD1; workchain byte 0x00 is 0,
     * 0xFF is -1. Used by TonConfig.validate() to cross-check the
     * recorded network/workchain against the address Core derived.
     */
    fun tonFriendlyNetworkAndWorkchain(address: String): Pair<String, Int>? {
        if (!isValidTonFriendly(address)) return null
        val raw = java.util.Base64.getUrlDecoder().decode(address)
        val network = when (raw[0].toInt() and 0xff) {
            0x11, 0x51 -> "mainnet"
            0x91, 0xD1 -> "testnet"
            else -> return null // unreachable: isValidTonFriendly checked it
        }
        val workchain = when (raw[1].toInt() and 0xff) {
            0x00 -> 0
            0xFF -> -1
            else -> return null // unreachable: isValidTonFriendly checked it
        }
        return network to workchain
    }

    fun isValidAddress(chain: Chain, address: String): Boolean = when (chain) {
        Chain.BTC -> isValidBtc(address)
        Chain.ETH -> isValidEth(address)
        Chain.TRX -> isValidTrx(address)
        Chain.TON -> isValidTon(address)
    }
}
