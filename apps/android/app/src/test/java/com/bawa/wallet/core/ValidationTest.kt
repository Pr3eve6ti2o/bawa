package com.bawa.wallet.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Validation rules for BTC SegWit (v0 Bech32 + v1 Bech32m taproot)
 * and TON friendly addresses (flags/workchain bytes + CRC16).
 *
 * The taproot vectors are built here by a small spec-side Bech32m
 * encoder (BIP-350: polymod constant 0x2bc830a3) — no hardcoded
 * bc1p string is trusted from memory. The TON vectors are built by
 * a spec-side CRC16 (poly 0x1021, init 0) over the 34 payload bytes.
 */
class ValidationTest {

    // --- BTC SegWit ------------------------------------------------------

    @Test
    fun v0FixtureAddressStillValid() {
        assertTrue(Validation.isValidBtcSegwit(Fixtures.BTC_ADDRESS_0))
    }

    @Test
    fun v0EncodedWithBech32IsValid() {
        val program = ByteArray(20) { it.toByte() }
        assertTrue(Validation.isValidBtcSegwit(bech32Encode("bc", 0, program, BECH32_CONST)))
    }

    @Test
    fun v1TaprootEncodedWithBech32mIsValid() {
        val program = ByteArray(32) { it.toByte() }
        assertTrue(Validation.isValidBtcSegwit(bech32Encode("bc", 1, program, BECH32M_CONST)))
    }

    @Test
    fun v1WithBech32ChecksumIsRejected() {
        // A taproot program with the wrong checksum constant must not pass.
        val program = ByteArray(32) { it.toByte() }
        assertFalse(Validation.isValidBtcSegwit(bech32Encode("bc", 1, program, BECH32_CONST)))
    }

    @Test
    fun v0WithBech32mChecksumIsRejected() {
        val program = ByteArray(20) { it.toByte() }
        assertFalse(Validation.isValidBtcSegwit(bech32Encode("bc", 0, program, BECH32M_CONST)))
    }

    @Test
    fun v1WithWrongProgramLengthIsRejected() {
        // Taproot is always a 32-byte program; a 20-byte v1 is not one.
        val program = ByteArray(20) { it.toByte() }
        assertFalse(Validation.isValidBtcSegwit(bech32Encode("bc", 1, program, BECH32M_CONST)))
    }

    @Test
    fun futureWitnessVersionIsRejected() {
        val program = ByteArray(32) { it.toByte() }
        assertFalse(Validation.isValidBtcSegwit(bech32Encode("bc", 2, program, BECH32M_CONST)))
    }

    @Test
    fun tamperedTaprootChecksumIsRejected() {
        val program = ByteArray(32) { it.toByte() }
        val address = bech32Encode("bc", 1, program, BECH32M_CONST)
        val last = address.last()
        val replacement = if (last == 'q') 'p' else 'q'
        assertFalse(Validation.isValidBtcSegwit(address.dropLast(1) + replacement))
    }

    // --- TON friendly ------------------------------------------------------

    @Test
    fun tonFriendlyValidFlagsAndWorkchainsPass() {
        assertTrue(Validation.isValidTonFriendly(tonFriendly(0x11, 0x00)))
        assertTrue(Validation.isValidTonFriendly(tonFriendly(0x51, 0x00)))
        assertTrue(Validation.isValidTonFriendly(tonFriendly(0x91, 0xFF)))
        assertTrue(Validation.isValidTonFriendly(tonFriendly(0xD1, 0xFF)))
    }

    @Test
    fun tonGuideFixtureAddressIsValid() {
        // Public-mnemonic fixture from docs/mainnet/MAINNET-GUIDE.md
        // (flags 0x51, workchain 0); it must never be funded.
        assertTrue(
            Validation.isValidTonFriendly("UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn")
        )
    }

    @Test
    fun tonFriendlyBadFlagsByteIsRejected() {
        assertFalse(Validation.isValidTonFriendly(tonFriendly(0x00, 0x00)))
        assertFalse(Validation.isValidTonFriendly(tonFriendly(0x10, 0x00)))
    }

    @Test
    fun tonFriendlyBadWorkchainByteIsRejected() {
        assertFalse(Validation.isValidTonFriendly(tonFriendly(0x11, 0x01)))
        assertFalse(Validation.isValidTonFriendly(tonFriendly(0x11, 0xFE)))
    }

    @Test
    fun tonFriendlyBadCrcIsRejected() {
        val address = tonFriendly(0x11, 0x00)
        val last = address.last()
        val replacement = if (last == 'A') 'B' else 'A'
        assertFalse(Validation.isValidTonFriendly(address.dropLast(1) + replacement))
    }

    @Test
    fun tonFriendlyShortInputIsRejected() {
        assertFalse(Validation.isValidTonFriendly("short"))
    }

    // --- Extended keys (1E-F07) ------------------------------------------
    // Vectors are spec-side constructions (82-byte payload: version,
    // depth, fingerprint, child, chain code, key data; Base58Check):
    // the public key data is the secp256k1 generator point
    // (x = 79BE667E…F81798), so the point check passes. Every vector
    // was verified first-hand against the JS reference validator
    // (tools/hdwallet-gen/extended-key.js) before embedding.

    @Test
    fun checkXpubAcceptsAccountXpubForEth() {
        assertTrue(Validation.checkXpub(XPUB_ACCT0, Chain.ETH).isSuccess)
        assertTrue(Validation.checkXpub(XPUB_ACCT0).isSuccess)
    }

    @Test
    fun checkXpubAcceptsZpubAndYpubForBtcOnly() {
        assertTrue(Validation.checkXpub(ZPUB_ACCT0, Chain.BTC).isSuccess)
        assertTrue(Validation.checkXpub(YPUB_ACCT0, Chain.BTC).isSuccess)
        assertTrue(Validation.checkXpub(XPUB_ACCT0, Chain.BTC).isSuccess)
        assertFalse(Validation.checkXpub(ZPUB_ACCT0, Chain.ETH).isSuccess)
        assertFalse(Validation.checkXpub(YPUB_ACCT0, Chain.ETH).isSuccess)
    }

    @Test
    fun checkXpubRejectsEveryVersionForTon() {
        assertFalse(Validation.checkXpub(XPUB_ACCT0, Chain.TON).isSuccess)
    }

    @Test
    fun checkXpubRejectsPrivateKeysIncludingPublicVersionWithZeroMarker() {
        // 1E-F07: the 0x00 marker byte at offset 45 is itself the
        // private signal — a private payload hiding under a public
        // version must still be caught.
        assertFalse(Validation.checkXpub(XPRV_ACCT0).isSuccess)
        assertTrue(Validation.isPrivateExtendedKey(XPRV_ACCT0))
        assertFalse(Validation.checkXpub(XPUB_PUBLIC_VERSION_PRIVATE_MARKER).isSuccess)
        assertTrue(Validation.isPrivateExtendedKey(XPUB_PUBLIC_VERSION_PRIVATE_MARKER))
    }

    @Test
    fun checkXpubRejectsGarbageBadChecksumBadPointAndBadDepthMetadata() {
        assertFalse(Validation.checkXpub("not-a-key").isSuccess)
        assertFalse(Validation.isPrivateExtendedKey("not-a-key"))
        assertFalse(Validation.checkXpub("").isSuccess)
        assertFalse(Validation.checkXpub(XPUB_BAD_CHECKSUM).isSuccess)
        assertFalse(Validation.checkXpub(XPUB_BAD_POINT).isSuccess)
        assertFalse(Validation.checkXpub(XPUB_DEPTH0_NONZERO_FINGERPRINT).isSuccess)
    }

    @Test
    fun validateAccountKeyRequiresDepth3Account0() {
        assertTrue(Validation.validateAccountKey(XPUB_ACCT0, Chain.ETH).isSuccess)
        assertFalse(Validation.validateAccountKey(XPUB_DEPTH2, Chain.ETH).isSuccess)
        // The depth-2 key is a structurally valid extended key — only
        // the account contract fails it.
        assertTrue(Validation.checkXpub(XPUB_DEPTH2, Chain.ETH).isSuccess)
    }

    // --- Solana ------------------------------------------------------------

    @Test
    fun solanaValidAddressPasses() {
        // OWNER_B (LiveBalanceRepositoryTest fixture) and the USDC
        // mint: real 32-byte base58 addresses.
        assertTrue(Validation.isValidSolana("DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK"))
        assertTrue(Validation.isValidSolana("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"))
    }

    @Test
    fun solanaWrongLengthIsRejected() {
        // Base58 "1" is a leading zero byte: 31 ones decode to 31
        // bytes, 33 ones to 33 — both the wrong length for Solana.
        assertFalse(Validation.isValidSolana("1".repeat(31)))
        assertFalse(Validation.isValidSolana("1".repeat(33)))
    }

    @Test
    fun solanaBadBase58IsRejected() {
        assertFalse(Validation.isValidSolana("DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSK0"))
        assertFalse(Validation.isValidSolana(""))
        assertFalse(Validation.isValidSolana("not-an-address"))
    }

    // --- Spec-side helpers (test only) -------------------------------------

    private companion object {
        const val BECH32_CONST = 1
        const val BECH32M_CONST = 0x2bc830a3
        const val CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

        // 1E-F07 extended-key vectors (see the tests above).
        const val XPUB_ACCT0 = "xpub6BemYiVNp19Zz8cJwY3X663dNHj5QRjN4dgPByiKNEFvKSBotr7D79u3ESvKYDR2Ezqom5MVJRVcP4v8i6CyGB3th3YhKSiQaNSebjYkzwM"
        const val ZPUB_ACCT0 = "zpub6qKJA3qD7NEXgizYcFcmWGEdiE1yHfiMtripkmW68F1gRdpGQASLMHDKGrqVY2is4H5RG2YcDkCi9e9G9V2zreR6RiwYVGMP7pZwNrsyw5r"
        const val YPUB_ACCT0 = "ypub6WV2rPAHxgh3qRoRmtq9JB98YFsXM3irykCbyNcCkEdoNY139WGmjDZBFesuY84wedxcWYx3m5rAGMXhRncz4QjVZPF7uMXtr6WHzEVETUn"
        const val XPRV_ACCT0 = "xprv9xfR9CxUydbGmeXqqWWWix6tpFtazy1WhQknPbJhotiwSdrfMJnxZMaZPAxwKHyqWEMP5aw3tDEjYcCBuScjYFcirSaA9nXxPHWbvLbNJrY"
        const val XPUB_PUBLIC_VERSION_PRIVATE_MARKER = "xpub6BemYiVNp19Zz8cJwY3X663dNHj5QRjN4dgPByiKNEFvKSBotr7D79u3EN7DQU8RuxoNz33yYxzCA3jyo77HJ7CtNStY17M1K9PqgTWooGf"
        const val XPUB_DEPTH2 = "xpub69mdgvyDG2wbzdX3Y4Cx5JEtQNvPFW454cWzPAkU5PkyAgo2kvMtwrkrsoQBmwh2tYKoCvH8752QeaGW4FK9wSBhN7n1M3jvgZh2AybKZQV"
        const val XPUB_DEPTH0_NONZERO_FINGERPRINT = "xpub67eHvn63ZXo8aTS6v2pi8o1uWwqK2HQuDgDxx4JuZCbrnNF1gAm7q7paLzyACbs78JHhDd8SQ4xLZCY7SVjUddVadmr5igd9GKtpQtYZWjk"
        const val XPUB_BAD_POINT = "xpub6BemYiVNp19Zz8cJwY3X663dNHj5QRjN4dgPByiKNEFvKSBotr7D79u3ETwSwAUXUEq4PVo6GhrC21YJYSxSFDjWjN6rjZQgZHtmhP6g5ho"
        const val XPUB_BAD_CHECKSUM = "xpub6BemYiVNp19Zz8cJwY3X663dNHj5QRjN4dgPByiKNEFvKSBotr7D79u3ESvKYDR2Ezqom5MVJRVcP4v8i6CyGB3th3YhKSiQaNSebjYkzw1"
    }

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

    private fun convertBits(data: ByteArray, from: Int, to: Int, pad: Boolean): IntArray? {
        var acc = 0
        var bits = 0
        val out = mutableListOf<Int>()
        val maxv = (1 shl to) - 1
        for (b in data) {
            val value = b.toInt() and 0xff
            acc = (acc shl from) or value
            bits += from
            while (bits >= to) {
                bits -= to
                out += (acc shr bits) and maxv
            }
        }
        if (pad) {
            if (bits > 0) out += (acc shl (to - bits)) and maxv
        } else if (bits >= from || ((acc shl (to - bits)) and maxv) != 0) {
            return null
        }
        return out.toIntArray()
    }

    private fun bech32Encode(hrp: String, version: Int, program: ByteArray, constant: Int): String {
        val fiveBit = convertBits(program, 8, 5, true) ?: error("convertBits failed")
        val data = intArrayOf(version) + fiveBit
        val values = bech32HrpExpand(hrp) + data + IntArray(6)
        val mod = bech32Polymod(values) xor constant
        val checksum = IntArray(6) { (mod shr (5 * (5 - it))) and 31 }
        val combined = data + checksum
        return hrp + "1" + combined.map { CHARSET[it] }.joinToString("")
    }

    private fun tonCrc16(data: ByteArray, length: Int): Int {
        var crc = 0
        for (i in 0 until length) {
            crc = crc xor ((data[i].toInt() and 0xff) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xffff
            }
        }
        return crc
    }

    private fun tonFriendly(flags: Int, workchain: Int): String {
        val raw = ByteArray(36)
        raw[0] = flags.toByte()
        raw[1] = workchain.toByte()
        for (i in 0 until 32) raw[2 + i] = i.toByte()
        val crc = tonCrc16(raw, 34)
        raw[34] = (crc shr 8).toByte()
        raw[35] = (crc and 0xff).toByte()
        return java.util.Base64.getUrlEncoder().encodeToString(raw)
    }
}
