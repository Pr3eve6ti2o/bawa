package com.bawa.wallet.chains

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * RP2-1: EIP-55 checksum against the specification's own
 * test vectors (EIP-55, "Test cases") — the four mixed-case
 * addresses, the two all-caps and the two all-lower outcomes
 * the spec lists. These pin the Keccak wiring end to end:
 * a wrong digest or a wrong threshold (>= 8) fails here.
 */
class Eip55Test {

    private val vectors = listOf(
        // The spec's checksummed results.
        "0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed",
        "0xfB6916095ca1df60bB79Ce92cE3Ea74c37c5d359",
        "0xdbF03B407c01E7cD3CBea99509d93f8DDDC8C6FB",
        "0xD1220A0cf47c7B9Be7A2E6BA89F429762e7b9aDb",
        // The spec's all-caps results.
        "0x52908400098527886E0F7030069857D2E4169EE7",
        "0x8617E340B3D01FA5F11F306F4090FD50E238070D",
        // The spec's all-lower results.
        "0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe",
        "0x27b1fdb04752bbc536007a920d24acb045561c26",
    )

    @Test
    fun specVectorsFromLowercaseInput() {
        for (expected in vectors) {
            assertEquals(expected, Eip55.checksum(expected.lowercase()))
        }
    }

    @Test
    fun checksumIsIdempotentAndCaseInsensitiveToInput() {
        for (expected in vectors) {
            assertEquals(expected, Eip55.checksum(expected))
            assertEquals(expected, Eip55.checksum(expected.uppercase()))
            assertEquals(expected, Eip55.checksum(expected.removePrefix("0x")))
        }
    }

    @Test
    fun nonAddressesPassThroughUnchanged() {
        // The boundary is a renderer, not a validator: input
        // that is not a 40-hex address comes back byte-identical
        // so the caller's own validation stays the only judge.
        assertEquals("", Eip55.checksum(""))
        assertEquals("0x123", Eip55.checksum("0x123"))
        assertEquals("not-an-address", Eip55.checksum("not-an-address"))
        val fortyOne = "0x" + "a".repeat(41)
        assertEquals(fortyOne, Eip55.checksum(fortyOne))
        val nonHex = "0x" + "g".repeat(40)
        assertEquals(nonHex, Eip55.checksum(nonHex))
    }
}
