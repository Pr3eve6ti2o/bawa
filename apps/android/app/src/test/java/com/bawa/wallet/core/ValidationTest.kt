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
