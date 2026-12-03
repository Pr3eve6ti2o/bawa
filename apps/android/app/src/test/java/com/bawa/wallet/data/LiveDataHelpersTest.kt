package com.bawa.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Parsing helpers for the live repositories: no provider answers, no network. */
class LiveDataHelpersTest {

    @Test
    fun base58ToHexAllOnesIsOneZeroByte() {
        // A zero value contributes no hex digits of its own: "1" is a
        // single leading zero byte, not two.
        assertEquals("00", base58ToHex("1"))
        assertEquals("0000", base58ToHex("11"))
        assertEquals("00000001", base58ToHex("1112"))
    }

    @Test
    fun base58ToHexRejectsBadInput() {
        assertNull(base58ToHex(""))
        assertNull(base58ToHex("0")) // '0' is not in the alphabet
        assertNull(base58ToHex("l")) // 'l' is not in the alphabet
    }

    @Test
    fun base58CheckToHexVerifiesChecksumAndStripsIt() {
        // DA-017: the payload hex only — 0x41 + 20 address bytes.
        // Vectors computed independently (Python base58check).
        assertEquals(
            "41a614f803b6fd780986a42c78ec9c7f77e6ded13c",
            base58CheckToHex("TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t"),
        )
        assertEquals(
            "410011223344556677889900aabbccddeeff001122",
            base58CheckToHex("T9yZXXENpbqxic5x9cpDXgfy32MeMezZT8"),
        )
    }

    @Test
    fun base58CheckToHexRejectsBadChecksumAndBadLength() {
        // Last character flipped: same shape, bad checksum.
        assertNull(base58CheckToHex("T9yZXXENpbqxic5x9cpDXgfy32MeMezZT9"))
        assertNull(base58CheckToHex("TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6u"))
        // Too short to hold 21 payload bytes + 4 checksum bytes.
        assertNull(base58CheckToHex("T9yZXXENpbqxic5x9cpDXgfy32MeMez"))
        assertNull(base58CheckToHex(""))
    }

    @Test
    fun base64ToHexDecodes() {
        // 32 zero bytes, base64 (TonCenter transaction-hash form).
        assertEquals("00".repeat(32), base64ToHex("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))
        assertNull(base64ToHex("not base64!!!"))
    }

    @Test
    fun decimalToBaseUnitsRejectsNegatives() {
        assertNull(decimalToBaseUnits("-1", 8))
        assertNull(decimalToBaseUnits("-0.5", 8))
        assertNull(decimalToBaseUnits("-0", 8))
        assertEquals(java.math.BigInteger("100000000"), decimalToBaseUnits("1", 8))
        assertEquals(java.math.BigInteger("50000000"), decimalToBaseUnits("0.5", 8))
    }
}
