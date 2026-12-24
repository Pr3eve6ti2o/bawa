package com.bawa.wallet.ui

import androidx.test.platform.app.InstrumentationRegistry
import com.bawa.wallet.engine.KeyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * B17 hygiene (Noone's practice): generates the entropy sample for a
 * NIST SP 800-22 run. WalletCore exposes no raw RNG stream, so the
 * sample is the entropy RECOVERED from generated 24-word phrases:
 * 24 words × 11 bits = 264 bits; the first 256 bits are the entropy,
 * the last 8 are the BIP39 checksum — which this test verifies
 * against SHA-256(entropy) for every phrase, proving the recovery is
 * exact. 49,152 phrases × 32 bytes = 1,572,864 bytes, the same volume
 * Noone's harness documents. The sample is a derived sample and is
 * reported as such wherever the results are filed.
 *
 * Run explicitly (not part of the routine suite):
 *   am instrument -e class com.bawa.wallet.ui.NistEntropyGenerationTest
 *
 * DEEP-FIX (DL-208): the explicit-run instruction is now
 * ENFORCED — without the `runNist` instrumentation argument
 * the test Assume-skips instead of generating 49,152 phrases
 * (and writing 1.5 MB to external storage) inside a routine
 * connected run:
 *   am instrument -e runNist true -e class ...NistEntropyGenerationTest
 */
class NistEntropyGenerationTest {

    @Test
    fun generateEntropySample() {
        org.junit.Assume.assumeTrue(
            "NIST entropy generation is explicit-only: pass -e runNist true",
            InstrumentationRegistry.getArguments().getString("runNist") == "true",
        )
        val phrases = 49_152
        val dir = InstrumentationRegistry.getInstrumentation()
            .targetContext.getExternalFilesDir(null)
        val out = File(dir, "nist-entropy.bin")
        val sha = MessageDigest.getInstance("SHA-256")
        FileOutputStream(out).buffered().use { stream ->
            repeat(phrases) { i ->
                val words = KeyEngine.createMnemonic(256).split(" ")
                assertEquals(24, words.size)
                // Pack 24×11 bits.
                val bits = StringBuilder(264)
                for (w in words) {
                    val idx = Bip39Wordlist.WORDS.indexOf(w)
                    assertTrue("generated word not in wordlist: $w", idx >= 0)
                    bits.append(idx.toString(2).padStart(11, '0'))
                }
                val entropy = ByteArray(32)
                for (b in 0 until 32) {
                    entropy[b] = bits.substring(b * 8, b * 8 + 8).toInt(2).toByte()
                }
                val checksumBits = bits.substring(256, 264).toInt(2)
                val expected = sha.digest(entropy)[0].toInt() and 0xff
                assertEquals("checksum mismatch at phrase $i", expected, checksumBits)
                stream.write(entropy)
            }
        }
        assertEquals(1_572_864L, out.length())
    }
}
