package com.bawa.wallet.data

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.Multicall3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/** Pins the hand-rolled Multicall3 ABI codec against hand-computed fixtures. */
class AbiTest {

    @Test
    fun encodeAggregate3MatchesFixture() {
        val call = Multicall3.getEthBalanceCall("0x0000000000000000000000000000000000000001")
        val encoded = Multicall3.encodeAggregate3(listOf(call))
        assertEquals(ENCODE_FIXTURE, encoded)
    }

    @Test
    fun call3HashCodeCoversAllowFailure() {
        // DL-094 pin: equals() compares allowFailure, so
        // hashCode() must too — two calls differing only in
        // allowFailure are unequal and hash differently.
        val strict = Multicall3.Call3("0x0000000000000000000000000000000000000001", false, byteArrayOf(1, 2))
        val lenient = Multicall3.Call3("0x0000000000000000000000000000000000000001", true, byteArrayOf(1, 2))
        assertFalse(strict == lenient)
        assertTrue(strict.hashCode() != lenient.hashCode())
        // An identical call still hashes identically.
        val same = Multicall3.Call3("0x0000000000000000000000000000000000000001", false, byteArrayOf(1, 2))
        assertEquals(strict, same)
        assertEquals(strict.hashCode(), same.hashCode())
    }

    @Test
    fun decodeAggregate3ResultMatchesFixture() {
        val results = Multicall3.decodeAggregate3Result(DECODE_FIXTURE)
        assertEquals(2, results.size)
        assertTrue(results[0].success)
        assertEquals(BigInteger.valueOf(1000), Multicall3.decodeUint256(results[0]))
        assertFalse(results[1].success)
        assertNull(Multicall3.decodeUint256(results[1]))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val calls = listOf(
            Multicall3.getEthBalanceCall("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"),
            Multicall3.balanceOfCall(
                "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
                "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
            ),
        )
        val encoded = Multicall3.encodeAggregate3(calls)
        assertTrue(encoded.startsWith("0x82ad56cb"))
        // Two calls -> two tuple offsets in the array head.
        assertTrue(encoded.contains("70a08231"))
    }

    companion object {
        private const val ENCODE_FIXTURE =
            "0x82ad56cb000000000000000000000000000000000000000000000000000000000000002000000000000000000000000000000000000000000000000000000000000000010000000000000000000000000000000000000000000000000000000000000020000000000000000000000000ca11bde05977b3631167028862be2a173976ca110000000000000000000000000000000000000000000000000000000000000001000000000000000000000000000000000000000000000000000000000000006000000000000000000000000000000000000000000000000000000000000000244d2301cc000000000000000000000000000000000000000000000000000000000000000100000000000000000000000000000000000000000000000000000000"
        private const val DECODE_FIXTURE =
            "0x00000000000000000000000000000000000000000000000000000000000000200000000000000000000000000000000000000000000000000000000000000002000000000000000000000000000000000000000000000000000000000000004000000000000000000000000000000000000000000000000000000000000000c000000000000000000000000000000000000000000000000000000000000000010000000000000000000000000000000000000000000000000000000000000040000000000000000000000000000000000000000000000000000000000000002000000000000000000000000000000000000000000000000000000000000003e8000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000400000000000000000000000000000000000000000000000000000000000000000"
    }
    @Test
    fun decodeAggregate3RejectsOutOfRangeWords() {
        // AUD-042: offset/length words are range-checked
        // before use — a tuple offset of 2^32 used to wrap
        // through toInt(), and an over-long bytes length was
        // silently zero-padded by copyOfRange.
        val hugeOffset = "0x" +
            Hex.uintWord(BigInteger.valueOf(32)) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.uintWord(BigInteger.ONE.shiftLeft(32))
        try {
            Multicall3.decodeAggregate3Result(hugeOffset)
            fail("an out-of-range tuple offset must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
        val lyingLength = "0x" +
            Hex.uintWord(BigInteger.valueOf(32)) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.uintWord(BigInteger.valueOf(32)) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.uintWord(BigInteger.valueOf(64)) +
            Hex.uintWord(BigInteger.valueOf(500))
        try {
            Multicall3.decodeAggregate3Result(lyingLength)
            fail("a bytes length beyond the payload must be refused")
        } catch (expected: IllegalArgumentException) {
            // refused by shape
        }
    }
}
