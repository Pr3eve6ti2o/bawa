package com.bawa.wallet.nonevm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

/**
 * AUD-005 (2026-12 re-audit): the WalletCore Solana output
 * conversion is deterministic — the output is Base58 by
 * construction, so it is ALWAYS Base58-decoded and
 * Base64-encoded. The shipped heuristic (length % 4 == 0 +
 * Base64 alphabet ⇒ "already Base64") misfired on roughly one
 * signed transfer in four, because the Base58 alphabet is a
 * subset of the Base64 alphabet and length was the only real
 * discriminator. These tests pin the round-trip over
 * signed-transaction-shaped payloads, including the exact
 * length-divisible-by-4 shapes the heuristic passed through
 * unconverted.
 */
class SolanaEncodingTest {

    /** A signed legacy transfer's shape: 64-byte signature +
     *  a shortvec-prefixed message (~110–215 bytes total). */
    private fun txShaped(seed: Int, messageBytes: Int): ByteArray {
        val random = Random(seed)
        val bytes = ByteArray(64 + messageBytes)
        random.nextBytes(bytes)
        return bytes
    }

    /** The retired heuristic, reproduced to prove the misfire
     *  set is real and covered below. */
    private fun oldHeuristicPassedThrough(value: String): Boolean =
        value.length % 4 == 0 &&
            value.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' }

    @Test
    fun `conversion round-trips signed-transaction shapes`() {
        for (seed in 0 until 40) {
            val payload = txShaped(seed, 100 + seed * 3)
            val base58 = Base58.encode(payload)
            val converted = SolanaEncoding.walletCoreOutputToBase64(base58)
            assertArrayEquals(
                "seed $seed must round-trip byte-for-byte",
                payload, Base64.getDecoder().decode(converted),
            )
        }
    }

    @Test
    fun `the heuristic misfire set is non-empty and now converts correctly`() {
        var misfires = 0
        for (seed in 0 until 200) {
            val payload = txShaped(seed, 110 + (seed % 60))
            val base58 = Base58.encode(payload)
            if (oldHeuristicPassedThrough(base58)) {
                misfires++
                // The old code returned the Base58 string as-is;
                // the RPC then Base64-decoded it into garbage.
                // The new conversion must recover the payload.
                val converted = SolanaEncoding.walletCoreOutputToBase64(base58)
                assertArrayEquals(payload, Base64.getDecoder().decode(converted))
            }
        }
        assertTrue(
            "the sweep must actually hit the misfire set (got $misfires)",
            misfires >= 10,
        )
    }

    @Test
    fun `known vector - the all-zero signature prefix`() {
        // 64 zero bytes Base58-encode to 64 '1's (length 64,
        // divisible by 4 — squarely in the old misfire set).
        val payload = ByteArray(64)
        val base58 = Base58.encode(payload)
        assertEquals("1".repeat(64), base58)
        assertTrue(oldHeuristicPassedThrough(base58))
        assertArrayEquals(
            payload,
            Base64.getDecoder().decode(SolanaEncoding.walletCoreOutputToBase64(base58)),
        )
    }

    @Test
    fun `a character outside the Base58 alphabet fails closed`() {
        // '0', 'O', 'I' and 'l' are valid Base64 characters but
        // not Base58 — a malformed output must throw here, never
        // be guessed at.
        for (bad in listOf("0", "O", "I", "l", "+/=")) {
            try {
                SolanaEncoding.walletCoreOutputToBase64("abc${bad}def")
                fail("expected a failure for '$bad'")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
    }
}
