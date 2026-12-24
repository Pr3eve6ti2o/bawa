package com.bawa.wallet.chains

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigInteger

/**
 * DEEP-FIX (DL-093): one shared uint256 word decode behind
 * both public contracts — Abi's nullable one and Erc20's
 * throwing one.
 */
class DecodeUint256Test {

    private val word: ByteArray =
        ByteArray(32) { if (it == 31) 42 else 0 }

    @Test
    fun bothContractsDecodeTheSameWord() {
        assertEquals(BigInteger("42"), Multicall3.decodeUint256(word))
        assertEquals(
            BigInteger("42"),
            Erc20.decodeUint256("0x" + word.joinToString("") { "%02x".format(it) }),
        )
    }

    @Test
    fun shortDataIsNullForAbiAndThrowsForErc20() {
        assertNull(Multicall3.decodeUint256(ByteArray(31)))
        try {
            Erc20.decodeUint256("0x1234")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals("uint256 result too short", e.message)
        }
    }

    @Test
    fun failedResultDecodesToNull() {
        assertNull(Multicall3.decodeUint256(Multicall3.Result(false, word)))
        assertEquals(BigInteger("42"), Multicall3.decodeUint256(Multicall3.Result(true, word)))
    }

    // BUGFIX B1 (DL-093): vector coverage for the one shared
    // decoder at both call sites — the unification itself
    // landed in DEEP-FIX; these pin the edges.
    @Test
    fun zeroAndMaxVectorsAgreeAtBothCallSites() {
        val zero = ByteArray(32)
        val max = ByteArray(32) { 0xFF.toByte() }
        for ((bytes, expected) in listOf(
            zero to BigInteger.ZERO,
            max to BigInteger.ONE.shiftLeft(256) - BigInteger.ONE,
        )) {
            assertEquals(expected, Multicall3.decodeUint256(bytes))
            assertEquals(
                expected,
                Erc20.decodeUint256("0x" + bytes.joinToString("") { "%02x".format(it) }),
            )
        }
    }

    @Test
    fun oversizedAndEmptyDataVectors() {
        // Longer than one word: the first word wins at both
        // sites (trailing returndata is not this value).
        val oversized = word + ByteArray(32) { 0xFF.toByte() }
        assertEquals(BigInteger("42"), Multicall3.decodeUint256(oversized))
        assertEquals(
            BigInteger("42"),
            Erc20.decodeUint256("0x" + oversized.joinToString("") { "%02x".format(it) }),
        )
        assertNull(Multicall3.decodeUint256(ByteArray(0)))
        try {
            Erc20.decodeUint256("0x")
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals("uint256 result too short", e.message)
        }
    }
}
