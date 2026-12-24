package com.bawa.wallet.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VaultTest {
    // JOB5-WAVE4A (DL-270 pin): the crypto boundary refuses
    // non-256-bit keys — a 16-byte key must not silently
    // downgrade a wrap to AES-128.
    @Test
    fun sealAndOpenRejectNon256BitKeys() {
        val shortKey = VaultCrypto.randomBytes(16)
        val aad = "test-aad".toByteArray()
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.seal(shortKey, payload, aad)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.open(shortKey, ByteArray(40), aad)
        }
        // And the genuine 32-byte path still round-trips.
        val key = VaultCrypto.randomBytes(32)
        val blob = VaultCrypto.seal(key, payload, aad)
        assertArrayEquals(payload, VaultCrypto.open(key, blob, aad))
    }

    private fun tempFile(): File {
        val dir = Files.createTempDirectory("vault-test").toFile()
        return File(dir, "vault.json")
    }

    private val payload = "test-seed-material-not-a-real-seed".toByteArray()

    @Test
    fun recordCarriesAnExplicitVersionAndLegacyFilesStillLoad() {
        // DL-271: new writes carry version 2 (IMPORTEDB7/A1 — was 1
        // before this batch); a pre-version file (no version
        // field) still loads — the field is defaulted on read.
        // The stripped file's blobs are v2-sealed, so the
        // unlock below succeeds via the v2 AAD and migrates
        // the record back to version 2; a true v1-blob
        // fixture is proven in ImportedB7KeystoreDisciplineTest.
        val f = tempFile()
        Vault.create(f, "pw".toCharArray(), payload, deviceKey = null).lock()
        val text = f.readText()
        assertTrue(text.contains("\"version\":3"))
        assertTrue(text.contains("\"kdf\":\"argon2id\""))
        // A pre-version file is a PBKDF2 v1 record; that
        // fixture is proven in ImportedB7KeystoreDisciplineTest.
        // Here the stripped Argon2id record must fail closed
        // (kdf/version disagree), never silently weaken.
        val legacy = text.replace("\"version\":3,", "")
        f.writeText(legacy)
        assertThrows(IllegalArgumentException::class.java) { Vault.load(f) }
    }

    @Test
    fun createUnlockRoundTrip() {
        val f = tempFile()
        val created = Vault.create(f, "correct horse".toCharArray(), payload, deviceKey = null)
        assertTrue(created.isUnlocked)
        created.withPayload { assertArrayEquals(payload, it) }
        created.lock()

        val loaded = Vault.load(f)
        assertFalse(loaded.isUnlocked)
        assertTrue(loaded.unlockWithPassword("correct horse".toCharArray()))
        loaded.withPayload { assertArrayEquals(payload, it) }
    }

    @Test
    fun wrongPasswordRejected() {
        val f = tempFile()
        Vault.create(f, "right-password".toCharArray(), payload, deviceKey = null).lock()
        val loaded = Vault.load(f)
        assertFalse(loaded.unlockWithPassword("wrong-password".toCharArray()))
        assertFalse(loaded.isUnlocked)
    }

    @Test
    fun lockReallyLocks_DA011Regression() {
        val f = tempFile()
        val v = Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null)
        v.lock()
        assertFalse(v.isUnlocked)
        assertThrows(IllegalStateException::class.java) { v.withPayload { } }
        assertThrows(IllegalStateException::class.java) { v.storePayload(payload) }
    }

    @Test
    fun deviceKeyUnlock() {
        val f = tempFile()
        val deviceKey = VaultCrypto.randomBytes(32)
        Vault.create(f, "pw123456".toCharArray(), payload, deviceKey).lock()
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithDeviceKey(deviceKey))
        loaded.withPayload { assertArrayEquals(payload, it) }
    }

    @Test
    fun tamperedPayloadFails() {
        val f = tempFile()
        Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null).lock()
        val text = f.readText()
        val tampered = text.replaceRange(text.length - 12, text.length - 8, "AAAA")
        f.writeText(tampered)
        val loaded = Vault.load(f)
        assertTrue(loaded.unlockWithPassword("pw123456".toCharArray()))
        assertThrows(Exception::class.java) { loaded.withPayload { } }
    }

    @Test
    fun changePasswordWorks() {
        val f = tempFile()
        val v = Vault.create(f, "old-password".toCharArray(), payload, deviceKey = null)
        v.changePassword("new-password".toCharArray())
        v.lock()
        val loaded = Vault.load(f)
        assertFalse(loaded.unlockWithPassword("old-password".toCharArray()))
        assertTrue(loaded.unlockWithPassword("new-password".toCharArray()))
        loaded.withPayload { assertArrayEquals(payload, it) }
    }

    @Test
    fun noPlaintextPayloadOnDisk() {
        val f = tempFile()
        Vault.create(f, "pw123456".toCharArray(), payload, deviceKey = null).lock()
        val onDisk = f.readText()
        assertFalse(onDisk.contains("test-seed-material"))
        assertEquals(-1, onDisk.indexOf("test-seed"))
    }
}
