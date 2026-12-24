package com.bawa.wallet.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * VLT-01 (Job 5 Wave 2B): a corrupt or tampered vault record must fail
 * CLOSED — a clean rejection/false, fast — never an uncaught throw out
 * of the unlock path and never a PBKDF2 hang honouring a stored
 * iteration count literally. Pre-fix, the Base64 decode and the
 * derivation ran OUTSIDE the try in unlockWithPassword/verifyPassword
 * and load() validated nothing, so every case below either threw
 * uncaught at unlock or (huge iterations) hung; each test therefore
 * fails pre-fix by construction.
 */
class VaultTamperTest {
    private fun tempFile(): File {
        val dir = Files.createTempDirectory("vault-tamper-test").toFile()
        return File(dir, "vault.json")
    }

    private val payload = "test-seed-material-not-a-real-seed".toByteArray()

    private fun createdFile(): File {
        val f = tempFile()
        Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null).lock()
        return f
    }

    private fun stringField(f: File, field: String): String {
        val m = Regex("\"$field\":\"([^\"]*)\"").find(f.readText())
        assertTrue("field $field present in record", m != null)
        return m!!.groupValues[1]
    }

    private fun rewriteStringField(f: File, field: String, newValue: String) {
        val text = f.readText()
        val replaced = Regex("\"$field\":\"[^\"]*\"").replace(text, "\"$field\":\"$newValue\"")
        assertTrue("field $field rewritten", replaced != text)
        f.writeText(replaced)
    }

    private fun rewriteIntField(f: File, field: String, newValue: Int) {
        val text = f.readText()
        val replaced = Regex("\"$field\":-?\\d+").replace(text, "\"$field\":$newValue")
        assertTrue("field $field rewritten", replaced != text)
        f.writeText(replaced)
    }

    @Test
    fun badBase64SaltIsRejectedAtLoad() {
        val f = createdFile()
        rewriteStringField(f, "saltB64", "!!!not-base64!!!")
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun badBase64PayloadIsRejectedAtLoad() {
        val f = createdFile()
        rewriteStringField(f, "payloadCipherB64", "%%%bad%%%")
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun zeroIterationsIsRejectedAtLoad() {
        val f = createdFile()
        // CMP-16: a v3 Argon2id record carries iterations=0;
        // zero Argon2 passes is the equivalent tamper.
        rewriteIntField(f, "argonIterations", 0)
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun negativeIterationsIsRejectedAtLoad() {
        val f = createdFile()
        rewriteIntField(f, "iterations", -5)
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test(timeout = 20000L)
    fun hugeIterationsIsRejectedFastNotHonoured() {
        val f = createdFile()
        // Pre-fix this count was honoured literally at unlock: 100M
        // PBKDF2 iterations is a permanent lockout / ANR. Post-fix the
        // record is rejected at load, immediately.
        rewriteIntField(f, "iterations", 100_000_000)
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun emptySaltIsRejectedAtLoad() {
        val f = createdFile()
        rewriteStringField(f, "saltB64", "")
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun truncatedSaltIsRejectedAtLoad() {
        val f = createdFile()
        // 5 chars is not a decodable Base64 length (mod 4 == 1).
        rewriteStringField(f, "saltB64", stringField(f, "saltB64").substring(0, 5))
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun truncatedWrappedBlobFailsCleanly() {
        val f = createdFile()
        // Valid Base64, but far too short to be a sealed blob: load
        // accepts the record structurally, unlock/verify fail closed
        // as clean false — no throw, stays locked.
        rewriteStringField(f, "passwordWrappedDkB64", stringField(f, "passwordWrappedDkB64").substring(0, 8))
        val loaded = Vault.load(f)
        assertFalse(loaded.unlockWithPassword("pw123456".toCharArray()))
        assertFalse(loaded.isUnlocked)
        assertFalse(loaded.verifyPassword("pw123456".toCharArray()))
    }

    @Test
    fun iterationCountBounds() {
        assertFalse(VaultCrypto.isValidIterationCount(0))
        assertFalse(VaultCrypto.isValidIterationCount(-1))
        assertFalse(VaultCrypto.isValidIterationCount(Int.MIN_VALUE))
        assertFalse(VaultCrypto.isValidIterationCount(VaultCrypto.MAX_PBKDF2_ITERATIONS + 1))
        assertFalse(VaultCrypto.isValidIterationCount(Int.MAX_VALUE))
        assertTrue(VaultCrypto.isValidIterationCount(1))
        assertTrue(VaultCrypto.isValidIterationCount(VaultCrypto.PBKDF2_ITERATIONS))
        assertTrue(VaultCrypto.isValidIterationCount(VaultCrypto.MAX_PBKDF2_ITERATIONS))
        assertTrue(VaultCrypto.MAX_PBKDF2_ITERATIONS == 10 * VaultCrypto.PBKDF2_ITERATIONS)
    }

    @Test
    fun appWrittenRecordAlwaysPassesValidationRoundTrip() {
        // The round-trip proof: a record the app itself writes — at
        // creation AND after a changePassword re-write — always passes
        // the new validation and still unlocks byte-for-byte.
        val f = tempFile()
        Vault.create(f, "first-password".toCharArray(), payload, deviceKey = null).lock()
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword("first-password".toCharArray()))
        loaded.withPayload { assertArrayEquals(payload, it) }
        assertTrue(loaded.verifyPassword("first-password".toCharArray()))

        loaded.changePassword("second-password".toCharArray())
        loaded.lock()
        val reloaded = Vault.load(f)
        assertFalse(reloaded.unlockWithPassword("first-password".toCharArray()))
        assertTrue(reloaded.unlockWithPassword("second-password".toCharArray()))
        reloaded.withPayload { assertArrayEquals(payload, it) }
    }
}
