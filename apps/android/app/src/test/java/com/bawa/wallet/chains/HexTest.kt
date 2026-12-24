package com.bawa.wallet.chains

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/** AUD-041: the ABI word encoders refuse out-of-domain inputs. */
class HexTest {

    @Test
    fun uintWordRejectsNegativesAndOverflow() {
        try {
            Hex.uintWord(BigInteger.valueOf(-1))
            fail("a negative uint256 must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        try {
            Hex.uintWord(BigInteger.ONE.shiftLeft(256))
            fail("a value above uint256 max must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        // The boundaries still encode.
        assertEquals("0".repeat(64), Hex.uintWord(BigInteger.ZERO))
        assertEquals("f".repeat(64), Hex.uintWord(BigInteger.ONE.shiftLeft(256) - BigInteger.ONE))
    }

    @Test
    fun toQuantityRejectsNegatives() {
        // DL-099 pin: a negative used to encode as "0x-1", an
        // invalid JSON-RPC quantity that only failed at the node.
        try {
            Hex.toQuantity(BigInteger.valueOf(-1))
            fail("a negative quantity must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        // Non-negatives still encode as before.
        assertEquals("0x0", Hex.toQuantity(BigInteger.ZERO))
        assertEquals("0x1a", Hex.toQuantity(BigInteger.valueOf(26)))
    }

    @Test
    fun parseLongIsExactAndRejectsOverflow() {
        // DEEP-F03: parseLong used to narrow with
        // BigInteger.toLong(), silently returning the low 64
        // bits — 0x10000000000000001 parsed to 1 and passed
        // RpcClient's chain-ID verification for Ethereum.
        assertEquals(1L, Hex.parseLong("0x1"))
        assertEquals(Long.MAX_VALUE, Hex.parseLong("0x7fffffffffffffff"))
        try {
            Hex.parseLong("0x10000000000000001")
            fail("a value above Long.MAX_VALUE must be refused, not wrapped")
        } catch (expected: ArithmeticException) {
            // refused exactly
        }
        try {
            Hex.parseLong("0x8000000000000000")
            fail("2^63 must be refused, not wrapped to Long.MIN_VALUE")
        } catch (expected: ArithmeticException) {
            // refused exactly
        }
    }

    @Test
    fun addressWordRejectsNonAddresses() {
        try {
            Hex.addressWord("0x1234567890abcdef1234567890abcdef1234567890abcdef12")
            fail("a 25-byte address must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        try {
            Hex.addressWord("0x1234")
            fail("a short address must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        assertEquals(
            "000000000000000000000000f278cf59f82edcf871d630f28ecc8056f25c1cdb",
            Hex.addressWord("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"),
        )
    }
// DEEP-FIX (DL-096): the prefix/case/whitespace contract is
    // uniform — inputs Eip55 accepts must not throw here.
    @Test
    fun uppercasePrefixAndWhitespaceAreAccepted() {
        assertEquals(BigInteger("255"), Hex.parseQuantity("0Xff"))
        assertEquals(BigInteger("255"), Hex.parseQuantity("  0xff  "))
        assertTrue(Hex.hexToBytes("0XFF").contentEquals(byteArrayOf(-1)))
        assertTrue(Hex.hexToBytes(" 0xff ").contentEquals(byteArrayOf(-1)))
        assertEquals(
            "000000000000000000000000" + "ab".repeat(20),
            Hex.addressWord("0X" + "AB".repeat(20)),
        )
    }

    @Test
    fun hexToBytesRejectsBadDigitsWithIllegalArgument() {
        try {
            Hex.hexToBytes("0xzz")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals("hexToBytes expects hex digits", e.message)
        }
    }
}
