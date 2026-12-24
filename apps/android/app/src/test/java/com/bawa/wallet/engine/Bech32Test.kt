package com.bawa.wallet.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BIP-173 reference vectors for the local segwit encoder (B24). */
class Bech32Test {

    @Test
    fun bip173_p2wpkhVector() {
        // The canonical BIP-173 example: HASH160 751e76e8…f1433bd6.
        val program = hex("751e76e8199196d454941c45d1b3a323f1433bd6")
        assertEquals(
            "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4",
            Bech32.encodeSegwit("bc", program),
        )
    }

    @Test
    fun bip173_p2wshVector() {
        // Expected value produced by an independent reference
        // implementation of BIP-173 (verified 2 Dec 2026) — a
        // 32-byte program yields a 62-character address.
        val program = hex("1863143c14c5166804bd19203356da136c985678cd4d27a1b8c6329604903262")
        assertEquals(
            "bc1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3qccfmv3",
            Bech32.encodeSegwit("bc", program),
        )
    }

    @Test
    fun checksumValidationAcceptsBech32AndBech32mAndRejectsDamage() {
        assertTrue(Bech32.isValidBech32("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"))
        assertTrue(Bech32.isValidBech32("BC1QW508D6QEJXTDG4Y5R3ZARVARY0C5XW7KV8F3T4"))
        // BIP-350 P2TR example (Bech32m checksum constant).
        assertTrue(Bech32.isValidBech32("bc1p5d7rjq7g6rdk2yhzks9smlaqtedr4dekq08ge8ztwac72sfr9rusxg3297"))
        assertFalse(Bech32.isValidBech32("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t5"))
        assertFalse(Bech32.isValidBech32("bc1Qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"))
        assertFalse(Bech32.isValidBech32("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t!"))
    }

    private fun hex(text: String): ByteArray =
        ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    // DEEP-FIX (DL-127): a version-0 program that is neither
    // 20 nor 32 bytes is refused, not encoded.
    @Test
    fun rejectsNonStandardProgramLengths() {
        for (size in listOf(0, 2, 19, 21, 31, 33, 40)) {
            try {
                Bech32.encodeSegwit("bc", ByteArray(size))
                org.junit.Assert.fail("size $size must be refused")
            } catch (expected: IllegalArgumentException) {
                // refused by the BIP-173 length rule
            }
        }
    }
}
